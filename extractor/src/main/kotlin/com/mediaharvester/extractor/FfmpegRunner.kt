package com.mediaharvester.extractor
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import com.mediaharvester.domain.VideoOutput
import com.yausername.ffmpeg.FFmpeg
import kotlinx.coroutines.*
import java.io.File

class FfmpegRunner(private val context: Context) {
 @OptIn(InternalCoroutinesApi::class)
 suspend fun run(arguments: List<String>): String = withTimeout(30*60*1000L) { withContext(Dispatchers.IO) {
  require(android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)<=4096) { "FFmpeg runtime requires 4 KiB pages" }
  FFmpeg.init(context)
  val root=File(context.noBackupFilesDir,"youtubedl-android/packages")
  val process=ProcessBuilder(listOf(File(context.applicationInfo.nativeLibraryDir,"libffmpeg.so").path,"-nostdin","-y","-v","error")+arguments).redirectErrorStream(true).apply {
   environment()["LD_LIBRARY_PATH"]=File(root,"ffmpeg/usr/lib").path+":"+File(root,"python/usr/lib").path
  }.start()
  val handle=currentCoroutineContext().job.invokeOnCompletion(onCancelling=true,invokeImmediately=true) { if(it!=null) process.destroyForcibly() }
  try {
   val log=StringBuilder()
   process.inputStream.bufferedReader().useLines { lines -> lines.forEach { if(log.length<8192) log.appendLine(it) } }
   currentCoroutineContext().ensureActive()
   val exitCode=process.waitFor()
   check(exitCode==0) { "FFmpeg exit $exitCode: ${log.toString().trim().takeLast(1800).ifBlank { "unsupported format, missing stream or damaged media" }}" }
   log.toString()
  } finally { handle.dispose(); if(process.isAlive) process.destroyForcibly() }
 } }
 suspend fun convert(input: File,output: File,format: String) {
  require(format in listOf("mp3","m4a","opus","mp4"))
  val args=if(format=="mp4") listOf("-c:v","libx264","-c:a","aac","-movflags","+faststart") else listOf("-vn","-c:a",when(format){"mp3"->"libmp3lame";"m4a"->"aac";else->"libopus"})
  run(listOf("-i",input.path)+args+output.path)
 }
 suspend fun convertVideoToMp4(input: File, output: File) {
  // Transcode only streams Android cannot identify as MP4-compatible.
  val types=withContext(Dispatchers.IO) {
   val extractor=MediaExtractor()
   try {
    extractor.setDataSource(input.path)
    (0 until extractor.trackCount).mapNotNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
   } catch (_: java.io.IOException) { emptyList() }
   catch (_: IllegalArgumentException) { emptyList() }
   finally { extractor.release() }
  }
  val video=if(types.firstOrNull{it.startsWith("video/")}=="video/avc") listOf("-c:v","copy")
   else listOf("-c:v","libx264","-preset","fast","-crf","18","-pix_fmt","yuv420p","-vf","pad=ceil(iw/2)*2:ceil(ih/2)*2")
  val audio=types.filter { it.startsWith("audio/") }
  val audioCodec=if(audio.isNotEmpty() && audio.all { it=="audio/mp4a-latm" }) "copy" else "aac"
  ensureNewOutput(output)
  try {
   run(listOf("-xerror","-protocol_whitelist","file,pipe","-format_whitelist","mov,matroska,webm,ogg,mpegts,mpeg,avi,flv,asf,m4v",
    "-i",input.path,"-map","0:V:0","-map","0:a?")+video+
    listOf("-c:a",audioCodec,"-movflags","+faststart","-f","mp4",output.path))
   check(VideoOutput.hasMp4Container(output)) { "输出不是有效的 MP4 容器" }
  } catch(e: Exception) {
   output.delete()
   if(e is TimeoutCancellationException) {
    currentCoroutineContext().ensureActive()
    error("MP4 转换超时，源文件已保留")
   }
   throw e
  }
 }
 private fun ensureNewOutput(output: File) {
  check(!output.exists() || output.delete()) { "无法清理之前未完成的 MP4 转换文件" }
 }
 suspend fun merge(video: File,audio: File,output: File) { run(listOf("-i",video.path,"-i",audio.path,"-map","0:v:0","-map","1:a:0","-c","copy","-movflags","+faststart",output.path)) }
}
