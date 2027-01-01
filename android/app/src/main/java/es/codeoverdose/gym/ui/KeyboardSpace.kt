package es.codeoverdose.gym.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Messages appear at the bottom, where the keyboard would cover them. Pressing
 * a button that may answer with one closes the keyboard first. */
@Composable internal fun closingKeyboard(action:()->Unit):()->Unit {
    val keyboard=LocalSoftwareKeyboardController.current
    return {keyboard?.hide();action()}
}

/** Three reads in a row without a keyboard, while a height is still reported,
 * mean that height is a leftover. One read with a keyboard takes that back. */
internal class KeyboardLeftover {
    private var misses=0
    fun read(visible:Boolean?):Boolean {
        misses=if(visible==false)minOf(misses+1,3) else 0
        return misses==3
    }
}

/** Keeps its content above the keyboard, with [gap] only while there is one.
 *
 * Android can cancel the keyboard's animation, as it does when the phone is
 * unlocked inside a workout. Compose then keeps the last height it was told and
 * leaves an empty band. The window's own insets are the truth, so they are read
 * again for as long as a height is reported. A keyboard that is really closing
 * changes its height all the time and is never taken for a leftover. */
@Composable internal fun AboveKeyboard(modifier:Modifier=Modifier,gap:Dp=0.dp,content:@Composable BoxScope.()->Unit) {
    val reported=WindowInsets.ime.getBottom(LocalDensity.current)
    val view=LocalView.current;val lifecycle=LocalLifecycleOwner.current.lifecycle
    var leftover by remember(reported) { mutableStateOf(false) }
    LaunchedEffect(view,lifecycle,reported) {
        if(reported>0)lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val reads=KeyboardLeftover()
            while(true) {
                delay(100)
                leftover=reads.read(ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()))
            }
        }
    }
    Box(modifier.then(if(leftover)Modifier else Modifier.imePadding().padding(bottom=if(reported>0)gap else 0.dp)),content=content)
}
