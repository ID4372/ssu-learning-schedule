package kr.ac.ssu.learningschedule.feature.account.presentation.login

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kr.ac.ssu.learningschedule.core.ui.PreparationContent

/** M1.1 인증 구현 전에는 계정 입력을 받거나 로그인 성공 이벤트를 발생시키지 않는다. */
@Composable
internal fun LoginScreen(onOpenPreview: (() -> Unit)?) {
    PreparationContent("학교 계정 로그인은 M1.1에서 제공할 예정입니다. 로그인 후 학사정보를 이용할 수 있습니다.") {
        Button(onClick = {}, enabled = false) { Text("로그인 (준비 중)") }
        if (onOpenPreview != null) {
            Text("디버그 전용 · 인증 없이 화면 구조만 확인합니다. 실제 학사정보는 표시하지 않습니다.")
            Button(onClick = onOpenPreview) { Text("화면 이동 미리보기") }
        }
    }
}
