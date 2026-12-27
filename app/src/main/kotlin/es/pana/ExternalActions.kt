package es.pana

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

internal fun Context.destination(command: Command): Intent? = when (command.kind) {
    Command.Kind.TIMER -> Intent(AlarmClock.ACTION_SET_TIMER)
        .putExtra(AlarmClock.EXTRA_LENGTH, command.number).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    Command.Kind.ALARM -> Intent(AlarmClock.ACTION_SET_ALARM)
        .putExtra(AlarmClock.EXTRA_HOUR, command.number / 60)
        .putExtra(AlarmClock.EXTRA_MINUTES, command.number % 60).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    Command.Kind.APP -> packageManager.getLaunchIntentForPackage(command.value)
    else -> null
}

internal fun Context.voiceClockIntent(command: Command): Intent? {
    if (!command.isClock) return null
    val intent = destination(command)?.addCategory(Intent.CATEGORY_VOICE) ?: return null
    val target = try {
        intent.resolveActivity(packageManager)
    } catch (_: SecurityException) {
        null
    } ?: return null
    // A system chooser is not a hands-free Clock handler.
    if (target.packageName == "android") return null
    return intent.setComponent(target)
}
