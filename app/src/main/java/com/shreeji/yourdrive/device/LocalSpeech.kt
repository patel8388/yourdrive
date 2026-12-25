package com.shreeji.yourdrive.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/** Foreground, single-utterance recognition; no automatic cloud fallback. */
class LocalSpeech(private val context:Context) {
    private var recognizer:SpeechRecognizer?=null
    fun available()=Build.VERSION.SDK_INT>=31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    fun stop(){val active=recognizer;recognizer=null;active?.cancel();active?.destroy()}
    fun start(language:String,partial:(String)->Unit,finished:(String)->Unit,failed:(String)->Unit){
        stop()
        if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)){
            failed("On-device speech recognition is unavailable on this phone.");return
        }
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            failed("Microphone permission is required for voice.");return
        }
        try{
            val speech=SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer=speech
            speech.setRecognitionListener(object:RecognitionListener{
                override fun onReadyForSpeech(params:Bundle?){}
                override fun onBeginningOfSpeech(){}
                override fun onRmsChanged(rmsdB:Float){}
                override fun onBufferReceived(buffer:ByteArray?){}
                override fun onEndOfSpeech(){}
                override fun onError(error:Int){if(recognizer===speech){stop();failed("Local speech unavailable or not understood (code $error). Try again, install offline speech data, or type.")}}
                override fun onResults(results:Bundle?){
                    if(recognizer!==speech)return
                    val text=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    stop()
                    if(text.isBlank())failed("No speech recognized.") else finished(text)
                }
                override fun onPartialResults(partialResults:Bundle?){
                    if(recognizer===speech)partial(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                }
                override fun onEvent(eventType:Int,params:Bundle?){}
            })
            speech.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))
        }catch(e:Exception){stop();failed("Cannot start on-device speech recognition.")}
    }
}
