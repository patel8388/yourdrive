package com.shreeji.yourdrive.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.shreeji.yourdrive.core.PhoneCommand

/** Called only after a user has reviewed the exact command in an approval dialog. */
object PhoneActions {
    fun open(context:Context,command:PhoneCommand):String {
        val intent=when(command.kind){
            PhoneCommand.Kind.WEBSITE -> Intent(Intent.ACTION_VIEW,Uri.parse(command.target))
            PhoneCommand.Kind.TIMER -> Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH,command.minutes*60).putExtra(AlarmClock.EXTRA_SKIP_UI,false)
            PhoneCommand.Kind.APP -> when(command.target){
                "Settings" -> Intent(Settings.ACTION_SETTINGS)
                "Camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                "Calculator" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
                "Calendar" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                else -> {
                    val pkg=when(command.target){
                        "WhatsApp"->"com.whatsapp"
                        "Chrome"->"com.android.chrome"
                        "Gmail"->"com.google.android.gm"
                        "Google Maps"->"com.google.android.apps.maps"
                        "YouTube"->"com.google.android.youtube"
                        else->return "Unsupported application."
                    }
                    context.packageManager.getLaunchIntentForPackage(pkg) ?: return "${command.target} is not installed."
                }
            }
        }
        return runCatching{
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Opened request: ${command.target}. Complete or review it in the target app."
        }.getOrElse{"No compatible app could open this request."}
    }
}
