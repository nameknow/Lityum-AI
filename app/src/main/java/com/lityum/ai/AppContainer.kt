package com.lityum.ai

import android.content.Context
import com.lityum.ai.data.KeystoreVault

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val vault: KeystoreVault by lazy { KeystoreVault(appContext) }
}
