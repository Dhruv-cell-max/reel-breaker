package com.reelguard.app.ui.protect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.reelguard.app.R
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.theme.Space

@Composable
fun ChangePinScreen(onBack: () -> Unit) {
    val messages = LocalMessages.current
    var verified by remember { mutableStateOf(false) }
    val changed = stringResource(R.string.pin_changed)
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.settings_change_pin), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.m)) {
            if (!verified) {
                PinForm(onVerified = { verified = true })
            } else {
                NewPinForm(onSaved = {
                    messages.show(changed)
                    onBack()
                })
            }
        }
    }
}
