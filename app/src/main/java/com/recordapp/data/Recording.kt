package com.recordapp.data

data class Recording(
    val id: Long,
    val fileName: String,
    val filePath: String,
    val duration: Long,
    val dateTime: String,
    val dateTimeMillis: Long,
    val transcript: String = ""
)
