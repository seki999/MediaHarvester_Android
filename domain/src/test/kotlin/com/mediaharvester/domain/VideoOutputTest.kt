package com.mediaharvester.domain

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VideoOutputTest {
 @get:Rule val folder=TemporaryFolder()
 private fun box(type: String, payload: ByteArray) = ByteBuffer.allocate(8+payload.size)
  .putInt(8+payload.size).put(type.toByteArray(Charsets.US_ASCII)).put(payload).array()
 private fun ftyp(brand: String, compatible: String="isommp42") =
  box("ftyp",brand.toByteArray(Charsets.US_ASCII)+ByteArray(4)+compatible.toByteArray(Charsets.US_ASCII))
 private fun detects(bytes: ByteArray, name: String="payload.part") =
  VideoOutput.hasMp4Container(folder.newFolder().resolve(name).apply { writeBytes(bytes) })

 @Test fun recognizesMp4FromBytesNotFilename() {
  assertTrue(detects(ftyp("isom")))
  assertTrue(detects(box("free",ByteArray(4))+ftyp("mp42"), "clip.webm"))
  assertTrue(detects(ftyp("zzzz","mp42")))
  assertFalse(detects(ftyp("qt  "), "clip.mp4"))
  assertFalse(detects(ftyp("3gp5"), "clip.mp4"))
  assertFalse(detects(ftyp("M4A "), "clip.mp4"))
  assertFalse(detects(byteArrayOf(0x1a,0x45,0xdf.toByte(),0xa3.toByte()), "clip.mp4"))
 }

 @Test fun rejectsShortOrInvalidBoxes() {
  assertFalse(detects(ftyp("isom").copyOf(12)))
  assertFalse(detects(ByteBuffer.allocate(8).putInt(4).put("free".toByteArray()).array()+ftyp("isom")))
  assertFalse(detects(box("mdat",ftyp("isom"))))
  assertFalse(detects(box("free",ByteArray(65_536))+ftyp("isom")))
 }

 @Test fun outputsCorrectNameAndDoesNotChangeAudioOrImages() {
  assertEquals("clip.mp4",VideoOutput.mp4Name("clip.MOV"))
  assertEquals("release.2.mp4",VideoOutput.mp4Name("release.2"))
  assertEquals("x".repeat(136)+".mp4",VideoOutput.mp4Name("x".repeat(160)))
  assertTrue(VideoOutput.isMp4Task("video/webm",""))
  assertTrue(VideoOutput.isMp4Task("video/quicktime","mp4"))
  assertFalse(VideoOutput.isMp4Task("video/mp4","mp3"))
  assertFalse(VideoOutput.isMp4Task("audio/mp4",""))
  assertFalse(VideoOutput.isMp4Task("image/png",""))
 }
}
