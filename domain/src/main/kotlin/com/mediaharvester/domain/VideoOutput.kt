package com.mediaharvester.domain

import java.io.File
import java.io.RandomAccessFile

object VideoOutput {
 fun isMp4Task(mime: String, conversion: String) =
  mime.startsWith("video/", ignoreCase = true) && (conversion.isEmpty() || conversion == "mp4")

 private val videoExtensions=setOf("mp4","m4v","mov","qt","webm","mkv","avi","flv","f4v","asf","wmv","ts","m2ts","mts","mpeg","mpg","vob","3gp","3g2","ogv")
 fun mp4Name(title: String, inputExtension: String = ""): String {
  val suffix=title.substringAfterLast('.', "").lowercase()
  val stem=if(suffix.isNotEmpty() && (suffix in videoExtensions || suffix.equals(inputExtension, true))) title.substringBeforeLast('.') else title
  return safeName(stem).take(136).trimEnd(' ','.').ifBlank { "media" } + ".mp4"
 }

 // HTTP downloads have a temporary .part name and response MIME types can be
 // wrong. Read bounded ISO BMFF headers, rather than using those hints.
 fun hasMp4Container(file: File): Boolean = RandomAccessFile(file,"r").use { input ->
  val length=input.length()
  val readLimit=minOf(length,65_536L)
  fun fourCc(): String = ByteArray(4).also { input.readFully(it) }.toString(Charsets.ISO_8859_1)
  var offset=0L
  while(offset+8<=readLimit) {
   input.seek(offset)
   val size32=input.readInt().toLong() and 0xffffffffL
   val type=fourCc()
   val header=if(size32==1L) 16L else 8L
   if(offset+header>readLimit) return@use false
   val size=when(size32) { 0L->length-offset; 1L->input.readLong(); else->size32 }
   if(size<header || size>length-offset) return@use false
   if(type=="ftyp") {
    if(size<header+8 || size>readLimit-offset || (size-header-8)%4!=0L) return@use false
    val brand=fourCc().lowercase()
    // MOV, 3GP and audio-only brands are not MP4 video containers, even
    // when a server gives them a .mp4 filename.
    if(brand=="qt  " || brand.startsWith("3g") || brand in setOf("m4a ","m4b ","m4p ","mjp2","avif","heic","heix","mif1")) return@use false
    fun mp4Brand(value: String) = value.startsWith("iso") || value.startsWith("mp4") ||
     value in setOf("avc1","av01","dash","msnv","m4v ","f4v ","cmfc","cmfs","mmp4","xavc")
    if(mp4Brand(brand)) return@use true
    input.skipBytes(4) // minor version
    while(input.filePointer+4<=offset+size) if(mp4Brand(fourCc().lowercase())) return@use true
    return@use false
   }
   offset+=size
  }
  false
 }
}
