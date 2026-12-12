package com.inspiredandroid.kai

import androidx.compose.runtime.Composable

object PreviewHooks {
    val formats = setOf("zip", "docx", "xlsx", "pptx")
    var extract: ((String, ByteArray) -> String)? = null
    var begin: () -> Unit = {}
    var finish: (String) -> Unit = {}
    var wallpaper: @Composable () -> Unit = {}
    var controls: @Composable () -> Unit = {}
}
