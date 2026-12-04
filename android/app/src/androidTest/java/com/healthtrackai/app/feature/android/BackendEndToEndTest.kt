package com.healthtrackai.app.feature.android

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.healthtrackai.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackendEndToEndTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun registerLoginAndPersistBodyWaterReminderAndHealthProfileThroughNestApi() {
        val runId = InstrumentationRegistry.getArguments().getString("e2eRunId")
            ?: error("Missing instrumentation argument e2eRunId")
        require(runId.matches(Regex("^[0-9]{12,18}$"))) { "e2eRunId must contain only timestamp digits" }
        val email = "healthtrack.e2e.$runId@example.test"
        val password = "E2eTest!${runId.takeLast(6)}Aa"
        val marker = "android-e2e-$runId"
        val skipRegistration = InstrumentationRegistry.getArguments().getString("e2eSkipRegistration") == "true"

        awaitText("Sức khỏe mỗi ngày")
        val loginEntryVisible = composeRule.onAllNodesWithText("Đăng nhập", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()
        if (loginEntryVisible) {
            composeRule.onNodeWithText("Đăng nhập", useUnmergedTree = true).performClick()
            if (skipRegistration) {
                typeInto("Email hoặc số điện thoại", email)
            } else {
                awaitText("Bạn chưa có tài khoản?")
                composeRule.onNodeWithText("Đăng ký").performClick()
                awaitText("Tạo tài khoản")

                typeInto("Họ và tên", "HealthTrack E2E $runId")
                typeInto("Email hoặc số điện thoại", email)
                typeInto("Mật khẩu", password)
                typeInto("Xác nhận mật khẩu", password)
                composeRule.onAllNodesWithText("Tạo tài khoản")[1].performScrollTo().performClick()
                awaitText("Đăng ký thành công")
            }

            typeInto("Mật khẩu", password)
            composeRule.onAllNodesWithText("Đăng nhập")[1].performScrollTo().performClick()
            awaitText("Thông tin đồng bộ từ máy chủ")

            composeRule.activityRule.scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
        } else {
            check(skipRegistration) { "Test account is already signed in; use e2eSkipRegistration=true" }
        }
        awaitText("Sức khỏe mỗi ngày")

        composeRule.onNodeWithContentDescription("Ghi nhanh").performClick()
        composeRule.onNodeWithText("Ghi cân nặng").performClick()
        typeInto("Chiều cao", "172")
        typeInto("Cân nặng", "68.5")
        composeRule.onNodeWithText("Lưu").performClick()
        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithText("Chiều cao", substring = true).fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithContentDescription("Ghi nhanh").performClick()
        composeRule.onNodeWithText("+250 ml nước").performClick()
        awaitText("Nước: 250 ml")

        composeRule.onNodeWithText("Hồ sơ").performClick()
        composeRule.onRoot().performTouchInput { swipeUp() }
        composeRule.onRoot().performTouchInput { swipeUp() }
        composeRule.onNodeWithText("Hồ sơ sức khỏe").performClick()
        awaitText("Thông tin sức khỏe do bạn cung cấp")
        typeInto("Ghi chú hồ sơ", marker)
        composeRule.onNodeWithText("Lưu").performClick()
        awaitText("Hồ sơ sức khỏe đã được lưu trên máy chủ.")

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        awaitText("Hồ sơ")
        composeRule.onNodeWithText("Nhắc lịch").performScrollTo().performClick()
        awaitText("Tạo")
        composeRule.onNodeWithText("Tạo").performClick()
        awaitText("Tạo nhắc lịch")
        typeInto("Tên nhắc lịch", "E2E water $runId")
        typeInto("Mục tiêu do bạn chọn (ml)", "2100")
        composeRule.onNodeWithText("Tạo lịch").performScrollTo().performClick()
        awaitText("E2E water $runId")
    }

    private fun typeInto(label: String, value: String) {
        val field = composeRule.onNodeWithText(label)
        field.performClick()
        field.performTextClearance()
        field.performTextInput(value)
    }

    private fun awaitText(text: String, timeoutMillis: Long = 30_000) {
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
