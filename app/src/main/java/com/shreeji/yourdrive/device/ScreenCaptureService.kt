package com.shreeji.yourdrive.device

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.shreeji.yourdrive.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

data class CaptureState(val running:Boolean=false,val text:String="",val error:String="")
object ScreenPreview {
    private val mutable=MutableStateFlow(CaptureState())
    val state=mutable.asStateFlow()
    internal fun update(s:CaptureState){ mutable.value=s }
    fun clear(){ mutable.value=CaptureState() }
}

/** One explicitly authorized frame, local OCR, no raw capture persisted or sent. */
class ScreenCaptureService:Service(){
    private var projection:MediaProjection?=null
    private var display:VirtualDisplay?=null
    private var reader:ImageReader?=null
    private var worker:HandlerThread?=null
    private var handler:Handler?=null
    private val captured=AtomicBoolean(false)
    private val ended=AtomicBoolean(false)
    private val timeout=Runnable { finish(CaptureState(error="Capture timed out or protected content was unavailable.")) }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="STOP"){ finish(CaptureState(error="Screen capture stopped."));return START_NOT_STICKY }
        if(projection!=null || worker!=null){return START_NOT_STICKY}
        val manager=requireNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel("capture","One-time screen capture",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getService(this,11,Intent(this,ScreenCaptureService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note=Notification.Builder(this,"capture").setContentTitle("YourDrive is reading one screen")
            .setContentText("Local text recognition only. Tap Stop to cancel.")
            .setSmallIcon(R.drawable.ic_yourdrive).setOngoing(true)
            .addAction(Notification.Action.Builder(null,"Stop",stop).build()).build()
        try{
            startForeground(105,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            ScreenPreview.update(CaptureState(running=true))
            val data=if(Build.VERSION.SDK_INT>=33) intent?.getParcelableExtra("permission",Intent::class.java)
                else @Suppress("DEPRECATION") (intent?.getParcelableExtra<Intent>("permission"))
            require(data!=null) { "Screen sharing permission missing." }
            val resultCode=intent?.getIntExtra("result",0)?:0
            val pm=getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p=pm.getMediaProjection(resultCode,data) ?: error("Screen sharing was not authorized.")
            projection=p
            val thread=HandlerThread("screen-ocr").apply { start() }; worker=thread
            val h=Handler(thread.looper);handler=h
            p.registerCallback(object:MediaProjection.Callback(){
                override fun onStop() { if(!captured.get()) finish(CaptureState(error="Screen sharing ended.")) }
            },h)
            val metrics=resources.displayMetrics
            val scale=min(1f,1600f/maxOf(metrics.widthPixels,metrics.heightPixels))
            val width=maxOf(1,(metrics.widthPixels*scale).toInt())
            val height=maxOf(1,(metrics.heightPixels*scale).toInt())
            val ir=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2);reader=ir
            ir.setOnImageAvailableListener({ source ->
                if(ended.get()) { source.acquireLatestImage()?.close();return@setOnImageAvailableListener }
                val frame=source.acquireLatestImage()?:return@setOnImageAvailableListener
                if(!captured.compareAndSet(false,true)){frame.close();return@setOnImageAvailableListener}
                try {
                    val bitmap=frame.use { image ->
                        val plane=image.planes[0]
                        val fullWidth=plane.rowStride/plane.pixelStride
                        val padded=Bitmap.createBitmap(fullWidth,height,Bitmap.Config.ARGB_8888)
                        padded.copyPixelsFromBuffer(plane.buffer)
                        val crop=Bitmap.createBitmap(padded,0,0,width,height)
                        if(crop!==padded) padded.recycle()
                        crop
                    }
                    releaseProjection()
                    val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    recognizer.process(InputImage.fromBitmap(bitmap,0))
                        .addOnSuccessListener { result -> finish(CaptureState(text=result.text.take(16_000),error=if(result.text.isBlank())"No readable text found." else "")) }
                        .addOnFailureListener { finish(CaptureState(error="Local OCR failed.")) }
                        .addOnCompleteListener { recognizer.close();bitmap.recycle() }
                } catch(e:Exception) { finish(CaptureState(error="Screen capture failed.")) }
            },h)
            display=p.createVirtualDisplay("YourDriveOneFrame",width,height,metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,ir.surface,null,h)
            h.postDelayed(timeout,20_000)
        } catch(e:Exception) { finish(CaptureState(error="Screen sharing unavailable. Permission and device support are required.")) }
        return START_NOT_STICKY
    }
    @Synchronized private fun releaseProjection() {
        display?.release();display=null
        reader?.close();reader=null
        val p=projection;projection=null
        runCatching { p?.stop() }
    }
    private fun finish(state:CaptureState) {
        if(!ended.compareAndSet(false,true))return
        handler?.removeCallbacks(timeout)
        releaseProjection()
        ScreenPreview.update(state)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy(){
        if(!ended.getAndSet(true)) ScreenPreview.update(CaptureState(error="Capture ended."))
        handler?.removeCallbacks(timeout)
        releaseProjection()
        worker?.quitSafely();worker=null;super.onDestroy()
    }
}
