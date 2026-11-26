package kr.ac.ssu.learningschedule.feature.account.presentation.login

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.ui.design.SsuWordmarkVector

private const val SSU_WORDMARK_ASPECT_RATIO = 179.2f / 75.7f
private val ControlCornerShape = RoundedCornerShape(12.dp)

@Composable
internal fun LoginScreen(
    uiState: LoginUiState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onOpenPreview: (() -> Unit)?,
    onRestore: () -> Unit = {}
) {
    var studentNumber by remember { mutableStateOf("") }
    // Deliberately not persisted in saved instance state: passwords remain memory-only.
    var password by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val keyboard = LocalSoftwareKeyboardController.current
    val passwordFocusRequester = remember { FocusRequester() }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                password = ""
                isPasswordVisible = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val isBusy = uiState.isLoading || uiState.isCleaningUp
    val canSubmit = !isBusy && studentNumber.isNotBlank() && password.isNotBlank()
    val hasError = uiState.message != null && !isBusy

    fun submitLogin(allowBlankValidation: Boolean = false) {
        if (isBusy) return
        if (!canSubmit) {
            if (allowBlankValidation) {
                keyboard?.hide()
                onLogin(studentNumber, password)
            }
            return
        }
        val submittedPassword = password
        password = ""
        isPasswordVisible = false
        keyboard?.hide()
        onLogin(studentNumber, submittedPassword)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                BrandHeader()

                Spacer(modifier = Modifier.height(24.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = "학교 계정 로그인",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { heading() }
                    )

                    uiState.message?.let { message ->
                        Spacer(modifier = Modifier.height(12.dp))
                        LoginErrorBanner(message = message)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        errorContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        errorBorderColor = MaterialTheme.colorScheme.error
                    )

                    Text(
                        text = "학번",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.clearAndSetSemantics { }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = studentNumber,
                        onValueChange = { studentNumber = it },
                        placeholder = {
                            Text(
                                text = "학번을 입력하세요",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        singleLine = true,
                        enabled = !isBusy,
                        isError = hasError,
                        shape = ControlCornerShape,
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { passwordFocusRequester.requestFocus() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .semantics { text = AnnotatedString("학번") }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "비밀번호",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.clearAndSetSemantics { }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = {
                            Text(
                                text = "비밀번호를 입력하세요",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        singleLine = true,
                        enabled = !isBusy,
                        isError = hasError,
                        shape = ControlCornerShape,
                        colors = fieldColors,
                        visualTransformation = if (isPasswordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { isPasswordVisible = !isPasswordVisible },
                                enabled = !isBusy,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPasswordVisible) {
                                        VisibilityOffIcon
                                    } else {
                                        VisibilityOnIcon
                                    },
                                    contentDescription = if (isPasswordVisible) {
                                        "비밀번호 숨기기"
                                    } else {
                                        "비밀번호 표시"
                                    },
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { submitLogin(allowBlankValidation = true) }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .focusRequester(passwordFocusRequester)
                            .semantics { text = AnnotatedString("비밀번호") }
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        enabled = canSubmit,
                        onClick = { submitLogin() },
                        shape = ControlCornerShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                    ) {
                        Text(
                            text = "로그인",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }

                    if (isBusy) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LoginBusyStatus(
                            isLoading = uiState.isLoading,
                            onLogout = onLogout
                        )
                    }

                    if (uiState.canRestore && !isBusy) {
                        TextButton(onClick = onRestore, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("저장된 로그인으로 재연결")
                        }
                    }

                    if (uiState.canRetryCleanup) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = onLogout,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("세션 정리 다시 시도")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "비밀번호는 기기에 저장하지 않습니다.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = "숭실대학교 공식 앱이 아닌 학생 프로젝트입니다.\n학교 계정 인증을 위해서만 인증정보를 사용합니다.",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                if (onOpenPreview != null && !isBusy) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "디버그 전용 · 인증 없이 화면 구조만 확인합니다. 실제 학사정보는 표시하지 않습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            password = ""
                            isPasswordVisible = false
                            onOpenPreview()
                        },
                        shape = ControlCornerShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("화면 이동 미리보기")
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            imageVector = SsuWordmarkVector,
            contentDescription = null,
            modifier = Modifier
                .widthIn(max = 168.dp)
                .fillMaxWidth(0.54f)
                .aspectRatio(SSU_WORDMARK_ASPECT_RATIO)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "숭실 학습 일정",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "시간표 · 학습 일정 · 학교 공지를 한곳에서",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LoginErrorBanner(message: String) {
    Surface(
        shape = ControlCornerShape,
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = ErrorOutlineIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun LoginBusyStatus(
    isLoading: Boolean,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp
            )
            Text(
                text = if (isLoading) {
                    "학교 인증 요청 중"
                } else {
                    "세션 정리 중 · 완료 후 다시 로그인할 수 있습니다."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
        if (isLoading) {
            TextButton(
                onClick = onLogout,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("로그인 취소 · 로그아웃")
            }
        }
    }
}

@Preview(name = "S01 Light", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginScreenLightPreview() {
    SsuScheduleTheme(darkTheme = false) {
        LoginScreen(
            uiState = LoginUiState(),
            onLogin = { _, _ -> },
            onLogout = {},
            onOpenPreview = null
        )
    }
}

@Preview(
    name = "S01 Dark",
    showBackground = true,
    widthDp = 390,
    heightDp = 844,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun LoginScreenDarkPreview() {
    SsuScheduleTheme(darkTheme = true) {
        LoginScreen(
            uiState = LoginUiState(),
            onLogin = { _, _ -> },
            onLogout = {},
            onOpenPreview = null
        )
    }
}

@Preview(name = "S01 Error", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginScreenErrorPreview() {
    SsuScheduleTheme(darkTheme = false) {
        LoginScreen(
            uiState = LoginUiState(
                message = "학교 계정 인증에 실패했습니다. 입력 정보를 확인해 주세요."
            ),
            onLogin = { _, _ -> },
            onLogout = {},
            onOpenPreview = null
        )
    }
}

@Preview(name = "S01 Compact 320dp 2.0x", showBackground = true, widthDp = 320, heightDp = 640, fontScale = 2.0f)
@Composable
private fun LoginScreenCompactLargeFontPreview() {
    SsuScheduleTheme(darkTheme = false) {
        LoginScreen(
            uiState = LoginUiState(),
            onLogin = { _, _ -> },
            onLogout = {},
            onOpenPreview = null
        )
    }
}
