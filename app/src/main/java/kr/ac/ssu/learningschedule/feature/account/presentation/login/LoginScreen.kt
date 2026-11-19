package kr.ac.ssu.learningschedule.feature.account.presentation.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal fun LoginScreen(
    uiState: LoginUiState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onOpenPreview: (() -> Unit)?
) {
    var studentNumber by remember { mutableStateOf("") }
    // Deliberately not rememberSaveable: passwords never enter saved instance state.
    var password by remember { mutableStateOf("") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val keyboard = LocalSoftwareKeyboardController.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                password = ""
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val isBusy = uiState.isLoading || uiState.isCleaningUp
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("학교 계정 로그인")
        uiState.message?.let { message -> Text(message) }
        OutlinedTextField(
            value = studentNumber,
            onValueChange = { studentNumber = it },
            label = { Text("학번") },
            singleLine = true,
            enabled = !isBusy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("비밀번호") },
            singleLine = true,
            enabled = !isBusy,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            enabled = !isBusy && studentNumber.isNotBlank() && password.isNotBlank(),
            onClick = {
                val submittedPassword = password
                password = ""
                keyboard?.hide()
                onLogin(studentNumber, submittedPassword)
            }
        ) { Text("로그인") }
        if (isBusy) {
            CircularProgressIndicator()
            Text(if (uiState.isLoading) "학교 인증 요청 중" else "세션 정리 중 · 완료 후 다시 로그인할 수 있습니다.")
        }
        if (uiState.isLoading) {
            TextButton(onClick = onLogout) { Text("로그인 취소 · 로그아웃") }
        }
        if (uiState.canRetryCleanup) {
            TextButton(onClick = onLogout) { Text("세션 정리 다시 시도") }
        }
        Text("비밀번호는 저장하지 않습니다. 학교 인증정보는 학교 인증에만 사용하며 공지 서버로 전송하지 않습니다.")
        if (onOpenPreview != null && !isBusy) {
            Text("디버그 전용 · 인증 없이 화면 구조만 확인합니다. 실제 학사정보는 표시하지 않습니다.")
            Button(onClick = {
                password = ""
                onOpenPreview()
            }) { Text("화면 이동 미리보기") }
        }
    }
}
