package com.lityum.ai.components

internal object ArtifactHtmlBuilder {
    internal const val SANDBOX_CSP_META =
        """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:;">"""

    private val HEAD_OPEN_REGEX = Regex("""<head\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SCRIPT_CLOSE_REGEX = Regex("""</script""", RegexOption.IGNORE_CASE)
    private val STYLE_CLOSE_REGEX = Regex("""</style""", RegexOption.IGNORE_CASE)

    internal fun injectCsp(html: String): String {
        val match = HEAD_OPEN_REGEX.find(html)
        return if (match != null) {
            html.substring(0, match.range.last + 1) + SANDBOX_CSP_META + html.substring(match.range.last + 1)
        } else {
            "<head>$SANDBOX_CSP_META</head>$html"
        }
    }

    internal fun buildSandboxedHtml(lang: String, content: String, isLight: Boolean): String {
        val bg = if (isLight) "#F8F5EE" else "#191815"
        val fg = if (isLight) "#1F1D1A" else "#F2EFE9"
        val card = if (isLight) "#FFFFFF" else "#24231F"
        val accent = if (isLight) "#C65D3B" else "#D97757"
        return when (lang) {
            "html", "htm" -> injectCsp(content)
            "svg" -> "<html><head>$SANDBOX_CSP_META</head><body style='margin:0;background:$bg;display:flex;align-items:center;justify-content:center;min-height:100vh;'>$content</body></html>"
            "css" -> {
                val safeCss = STYLE_CLOSE_REGEX.replace(content) { "<\\/style" }
                "<html><head>$SANDBOX_CSP_META<style>$safeCss</style></head><body style='background:$bg;color:$fg;font-family:sans-serif;padding:16px'><h3>CSS Önizleme</h3><div class='card box container'>Örnek içerik</div></body></html>"
            }
            "js", "javascript" -> {
                val safeJs = SCRIPT_CLOSE_REGEX.replace(content) { "<\\/script" }
                "<html><head>$SANDBOX_CSP_META</head><body style='background:$bg;color:$fg;font-family:monospace;padding:14px'><pre id='out'></pre><script>const o=document.getElementById('out');console.log=(...a)=>{o.textContent+=a.join(' ')+'\\n'};try{$safeJs}catch(e){o.textContent+='Hata: '+e.message}</script></body></html>"
            }
            "mermaid" -> buildMermaidHtml(content, bg, fg, card, accent)
            else -> {
                val escaped = content.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                "<html><head>$SANDBOX_CSP_META</head><body style='background:$bg;color:$fg;font-family:monospace;padding:12px'><pre>$escaped</pre></body></html>"
            }
        }
    }

    private fun buildMermaidHtml(content: String, bg: String, fg: String, card: String, accent: String): String {
        val escaped = content
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("\${", "\\\${")
            .replace("</", "<\\/")
        return """
            <html><head>$SANDBOX_CSP_META</head><body style="margin:0;padding:16px;background:$bg;color:$fg;font-family:sans-serif">
            <div id="chart"></div><script>
            const esc=s=>String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;').replace(/'/g,'&#39;');
            const src=`$escaped`.split('\n').map(s=>s.trim()).filter(Boolean);
            const edges=[];const nodes={};const order=[];
            const addNode=(id,lbl)=>{if(!nodes[id]){nodes[id]=lbl||id;order.push(id);}else if(lbl){nodes[id]=lbl;}};
            const parseNode=(raw)=>{const m=raw.match(/^([A-Za-z0-9_]+)(?:\[(.*?)\]|\((.*?)\)|\{(.*?)\})?$/);return m?{id:m[1],lbl:m[2]||m[3]||m[4]||m[1]}:{id:raw,lbl:raw};};
            for(const ln of src){if(/^(graph|flowchart|sequenceDiagram)/i.test(ln))continue;
              let m=ln.match(/^(.+?)\s*[-=.]+>\s*(?:\|(.*?)\|\s*)?(.+)$/);
              if(m){const a=parseNode(m[1].trim()),b=parseNode(m[3].trim());addNode(a.id,a.lbl);addNode(b.id,b.lbl);edges.push({from:a.id,to:b.id,lbl:m[2]||''});continue;}
              m=ln.match(/^([A-Za-z0-9_]+)\s*-\>>?\s*([A-Za-z0-9_]+)\s*:\s*(.*)$/);
              if(m){addNode(m[1],m[1]);addNode(m[2],m[2]);edges.push({from:m[1],to:m[2],lbl:m[3]});}
            }
            const w=Math.max(320,order.length*150),h=Math.max(220,order.length*82);
            const pos={};order.forEach((id,i)=>{pos[id]={x:40+(i%2)*140,y:24+i*74};});
            let svg='<svg width="100%" viewBox="0 0 '+w+' '+h+'" xmlns="http://www.w3.org/2000/svg"><defs><marker id="ar" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto"><path d="M0,0 L8,4 L0,8 Z" fill="$accent"/></marker></defs>';
            for(const e of edges){const a=pos[e.from],b=pos[e.to];if(!a||!b)continue;svg+='<line x1="'+(a.x+65)+'" y1="'+(a.y+40)+'" x2="'+(b.x+65)+'" y2="'+b.y+'" stroke="$accent" stroke-width="2" marker-end="url(#ar)"/>';if(e.lbl)svg+='<text x="'+((a.x+b.x)/2+65)+'" y="'+((a.y+b.y)/2+20)+'" fill="$fg" font-size="11" text-anchor="middle">'+esc(e.lbl)+'</text>';}
            for(const id of order){const p=pos[id];svg+='<rect x="'+p.x+'" y="'+p.y+'" width="130" height="40" rx="10" fill="$card" stroke="$accent" stroke-width="1.5"/><text x="'+(p.x+65)+'" y="'+(p.y+25)+'" fill="$fg" font-size="12" text-anchor="middle">'+esc(nodes[id].slice(0,22))+'</text>';}
            svg+='</svg>';document.getElementById('chart').innerHTML=order.length?svg:'<pre>'+esc(src.join('\n'))+'</pre>';
            </script></body></html>
        """.trimIndent()
    }
}
