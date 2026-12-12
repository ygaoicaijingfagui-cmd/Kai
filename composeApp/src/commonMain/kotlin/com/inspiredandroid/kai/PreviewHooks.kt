package com.inspiredandroid.kai

import androidx.compose.runtime.Composable

object PreviewHooks {
    val formats = setOf("zip", "docx", "xlsx", "pptx")
    var extract: ((String, ByteArray) -> String)? = null
    var begin: () -> Unit = {}
    var finish: (String) -> Unit = {}
    var wallpaper: @Composable () -> Unit = {}
    var folder: @Composable ((List<Pair<String, String>>) -> Unit) -> Unit = { _ -> }
    val showBudget = androidx.compose.runtime.mutableStateOf(true)
    var controls: @Composable () -> Unit = {}
}
