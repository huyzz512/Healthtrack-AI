package com.healthtrackai.app.feature.android

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
    fun registerOrResumeAndPersistBodyWaterReminderAndHealthProfileThroughNestApi() {
        val runId = InstrumentationRegistry.getArguments().getString("e2eRunId")
            ?: error("Missing instrumentation argument e2eRunId")
        require(runId.matches(Regex("^[0-9]{12,18}$"))) { "e2eRunId must contain only timestamp digits" }
        val email = "healthtrack.e2e.$runId@example.test"
        val password = "E2eTest!${runId.takeLast(6)}Aa"
        val marker = "android-e2e-$runId"
        val skipBodyAndWater = InstrumentationRegistry.getArguments().getString("e2eSkipBodyWater") == "true"

        awaitText("Sức khỏe mỗi ngày")
        val loginEntryVisible = composeRule.onAllNodesWithText("Đăng nhập", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()
        if (loginEntryVisible) {
            composeRule.onNodeWithText("Đăng nhập", useUnmergedTree = true).performClick()
            awaitText("Bạn chưa có tài khoản?")
            composeRule.onNodeWithText("Đăng ký").performClick()
            awaitText("Tạo tài khoản")

            typeInto("Họ và tên", "HealthTrack E2E $runId")
            typeInto("Email hoặc số điện thoại", email)
            typeInto("Mật khẩu", password)
            typeInto("Xác nhận mật khẩu", password)
            composeRule.onAllNodesWithText("Tạo tài khoản")[1].performScrollTo().performClick()
            awaitText("Đăng ký thành công")

            typeInto("Mật khẩu", password)
            composeRule.onAllNodesWithText("Đăng nhập")[1].performScrollTo().performClick()
            awaitText("Tài khoản")

            composeRule.activityRule.scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
        }
        awaitText("Sức khỏe mỗi ngày")

        if (!skipBodyAndWater) {
            composeRule.onNodeWithContentDescription("Ghi nhanh").performClick()
            composeRule.onNodeWithText("Ghi cân nặng").performClick()
            typeInto("Chiều cao", "172")
            typeInto("Cân nặng", "68.5")
            composeRule.onNodeWithText("Lưu").performClick()
            composeRule.waitUntil(30_000) {
                composeRule.onAllNodesWithText("Chiều cao", substring = true).fetchSemanticsNodes().isEmpty()
            }

            tapTab("Hôm nay")
            composeRule.onNodeWithText("Nước uống").performScrollTo()
            awaitText("Nước uống")
            composeRule.onNodeWithText("+250 ml").performClick()
            awaitText("Đã ghi nhận 250 ml nước.")
            tapTab("Hồ sơ")
            composeRule.onNodeWithText("Nhắc lịch").performScrollTo()
            composeRule.onNodeWithText("Nhắc lịch").performClick()
            awaitText("ml đã ghi nhận")
            composeRule.activityRule.scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
            awaitText("Hồ sơ")
        }

        composeRule.onNodeWithText("Hồ sơ").performClick()
        scrollUntilVisible("Hồ sơ sức khỏe")
        composeRule.onNodeWithText("Hồ sơ sức khỏe").performClick()
        awaitText("Thông tin cơ bản")
        composeRule.onNodeWithTag("health-profile-list")
            .performScrollToNode(hasText("Ghi chú hồ sơ"))
        typeInto("Ghi chú hồ sơ", marker)
        composeRule.onNodeWithText("Lưu").performClick()
        composeRule.onNodeWithTag("health-profile-list")
            .performScrollToNode(hasText("Hồ sơ sức khỏe đã được lưu trên máy chủ."))
        awaitText("Hồ sơ sức khỏe đã được lưu trên máy chủ.")

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        awaitText("Hồ sơ")
        scrollUntilVisible("Nhắc lịch")
        composeRule.onNodeWithText("Nhắc lịch").performClick()
        awaitText("Nhắc lịch")
        composeRule.onNodeWithContentDescription("Tạo nhắc lịch").performClick()
        awaitText("Tạo nhắc lịch")
        typeInto("Tên nhắc lịch", "E2E water $runId")
        typeInto("Mục tiêu nước (ml)", "2100")
        composeRule.onAllNodesWithText("Tạo nhắc lịch").onLast().performClick()
        awaitText("E2E water $runId")
    }

    private fun typeInto(label: String, value: String) {
        val field = composeRule.onNodeWithText(label)
        field.performClick()
        field.performTextClearance()
        field.performTextInput(value)
    }

    private fun tapTab(label: String) {
        val xFraction = when (label) {
            "Hôm nay" -> 0.375f
            "Hồ sơ" -> 0.875f
            else -> error("Unsupported dashboard tab: $label")
        }
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        composeRule.onRoot().performTouchInput {
            click(Offset(rootBounds.width * xFraction, rootBounds.height * 0.88f))
        }
    }

    private fun scrollUntilVisible(text: String, maxSwipes: Int = 8) {
        repeat(maxSwipes) {
            if (composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) {
                return
            }
            composeRule.onRoot().performTouchInput { swipeUp() }
        }
        awaitText(text)
    }

    private fun awaitText(text: String, timeoutMillis: Long = 30_000) {
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

}
