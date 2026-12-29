package es.pana

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

private fun Command.clockAction() = when (kind) {
    Command.Kind.ALARM -> AlarmClock.ACTION_SET_ALARM
    Command.Kind.TIMER -> AlarmClock.ACTION_SET_TIMER
    else -> null
}

internal fun Context.destination(command: Command): Intent? = when (command.kind) {
    Command.Kind.TIMER -> Intent(command.clockAction())
        .putExtra(AlarmClock.EXTRA_LENGTH, command.number).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    Command.Kind.ALARM -> Intent(command.clockAction())
        .putExtra(AlarmClock.EXTRA_HOUR, command.number / 60)
        .putExtra(AlarmClock.EXTRA_MINUTES, command.number % 60).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    Command.Kind.APP -> packageManager.getLaunchIntentForPackage(command.value)
    else -> null
}

internal fun Context.voiceClockTarget(command: Command): ComponentName? {
    val action = command.clockAction() ?: return null
    val intent = Intent(action).addCategory(Intent.CATEGORY_VOICE)
    val target = try {
        intent.resolveActivity(packageManager)
    } catch (_: SecurityException) {
        null
    } ?: return null
    // A system chooser is not a hands-free Clock handler.
    if (target.packageName == "android" || target.packageName == packageName) return null
    return target
}

internal fun Context.voiceClockIntent(command: Command, target: ComponentName): Intent? =
    if (command.isClock && command.alternative == null && voiceClockTarget(command) == target) {
        destination(command)?.addCategory(Intent.CATEGORY_VOICE)?.setComponent(target)
    } else null
