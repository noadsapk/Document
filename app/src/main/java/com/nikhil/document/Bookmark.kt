package com.nikhil.document

import java.io.Serializable

data class Bookmark(
    var title: String,
    val pageIndex: Int,
    val level: Int = 0
) : Serializable
