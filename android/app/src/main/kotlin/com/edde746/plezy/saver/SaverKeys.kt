package com.edde746.plezy.saver

import android.view.KeyEvent

/** Plebz: what the remote does while the screensaver shows. */
internal enum class SaverKey { OPEN, PREVIOUS, NEXT, PLAY, CLOSE, PASS;

    companion object {
        fun of(keyCode: Int): SaverKey = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> OPEN
            KeyEvent.KEYCODE_DPAD_LEFT -> PREVIOUS
            KeyEvent.KEYCODE_DPAD_RIGHT -> NEXT
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> PLAY
            // The television's own: the picture stays.
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE,
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_TV_POWER, KeyEvent.KEYCODE_TV_INPUT -> PASS
            else -> CLOSE
        }
    }
}
