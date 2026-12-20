$ErrorActionPreference='Stop'
$taskSource=Get-Content android/qa/product-device-qa.ps1 -Raw -Encoding UTF8
. ([scriptblock]::Create($taskSource.Substring(0,$taskSource.IndexOf('try{'))))
$taskInitialFont=(Invoke-QAdb shell settings get system font_scale).Trim()
$taskInitialDensity=(Invoke-QAdb shell wm density)-join ''
$taskInitialNight=(Invoke-QAdb shell cmd uimode night)-join ''
$taskInitialAnimation=(Invoke-QAdb shell settings get global animator_duration_scale).Trim()
$taskInitialIme=(Invoke-QAdb shell settings get secure show_ime_with_hard_keyboard).Trim()
$taskChecks=@()
try{
 Invoke-QAdb shell settings put global animator_duration_scale 1|Out-Null
 Invoke-QAdb shell settings put secure show_ime_with_hard_keyboard 1|Out-Null
 foreach($taskConfig in @(@{Mode='light';Layout='standard'},@{Mode='dark';Layout='standard'},@{Mode='light';Layout='large'},@{Mode='dark';Layout='large'})){
  $Mode=$taskConfig.Mode;$Layout=$taskConfig.Layout
  Invoke-QAdb shell wm density $(if($Layout -eq 'large'){540}else{480})|Out-Null
  Invoke-QAdb shell settings put system font_scale $(if($Layout -eq 'large'){'2.0'}else{'1.0'})|Out-Null
  Invoke-QAdb shell cmd uimode night $(if($Mode -eq 'dark'){'yes'}else{'no'})|Out-Null
  Q-Home;Q-Open 'Tiếp tục';Q-Open 'Tiếp tục';Q-Open 'Bắt đầu';Q-Open 'Đồng ý trải nghiệm AI mẫu'
  P-Reveal 'Bước chân';P-SwipeContent (Read-QUi);P-Shot 'metric-detail'
  Q-Open 'Gửi tin nhắn';Q-Open 'Một bài thở ngắn'
  Start-Sleep -Milliseconds 1500
  P-Reveal 'Ngồi thoải mái, hít vào nhẹ nhàng rồi thở ra chậm. Dừng lại nếu thấy khó chịu.'
  P-SwipeContent (Read-QUi);P-Shot 'chat-reply'
  Q-Open 'Tin nhắn'
  Invoke-QAdb shell input text 'Xin%schao'|Out-Null
  Start-Sleep -Milliseconds 700
  Shot-Q ('motion-'+$Mode+'-'+$Layout+'-keyboard')
  # An IME request is not proof that LDPlayer rendered a software keyboard.
  $taskImeRequested=@(Invoke-QAdb shell dumpsys input_method|Select-String 'mInputShown=true').Count -gt 0
  if(-not $taskImeRequested){throw "Editor did not request input: $Mode/$Layout"}
  Invoke-QAdb shell input keyevent 4|Out-Null
  if($Mode -eq 'light'){
   Q-Home;Q-Open 'Tiếp tục';Q-Open 'Tiếp tục';Q-Open 'Bắt đầu';Q-Open 'Đồng ý trải nghiệm AI mẫu'
   Q-Open 'Thêm bản ghi';Q-Open 'Cân nặng';Q-Open 'Cân nặng (kg)'
   Invoke-QAdb shell input text '60.5'|Out-Null
   Start-Sleep -Milliseconds 700
   Shot-Q ('motion-'+$Mode+'-'+$Layout+'-weight-keyboard')
   Invoke-QAdb shell input keyevent 4|Out-Null
   Invoke-QAdb shell input keyevent 61|Out-Null
   Q-Open 'Lưu bản ghi';Q-Open 'Hồ sơ';P-Reveal 'Cân nặng: 60,5 kg';P-Shot 'weight-saved'
  }
  $taskChecks += [pscustomobject]@{Mode=$Mode;Layout=$Layout;ReplyReachable=$true;KeyboardRequested=$taskImeRequested;SoftwareKeyboardOverlap="NOT_VERIFIED";WeightSaveVerified=($Mode -eq 'light');Passed=$true}
  $taskChecks[-1]|ConvertTo-Json -Compress
 }
 Invoke-QAdb shell settings put global animator_duration_scale 0|Out-Null
 Q-Home;Q-Open 'Tiếp tục';Q-Open 'Tiếp tục';Q-Open 'Bắt đầu';Q-Open 'Đồng ý trải nghiệm AI mẫu'
 Q-Open 'Phân tích';Q-Open 'Tháng';P-Shot 'reduced-motion'
 $taskChecks += [pscustomobject]@{AnimatorScale=0;NavigationAndChartReachable=$true;Passed=$true}
}finally{
 if($taskInitialDensity -match 'Override density: (\d+)'){Invoke-QAdb shell wm density $Matches[1]|Out-Null}else{Invoke-QAdb shell wm density reset|Out-Null}
 Invoke-QAdb shell settings put system font_scale $taskInitialFont|Out-Null
 Invoke-QAdb shell cmd uimode night $(if($taskInitialNight -match 'yes'){'yes'}else{'no'})|Out-Null
 if($taskInitialAnimation -eq 'null'){Invoke-QAdb shell settings delete global animator_duration_scale|Out-Null}else{Invoke-QAdb shell settings put global animator_duration_scale $taskInitialAnimation|Out-Null}
 if($taskInitialIme -eq 'null'){Invoke-QAdb shell settings delete secure show_ime_with_hard_keyboard|Out-Null}else{Invoke-QAdb shell settings put secure show_ime_with_hard_keyboard $taskInitialIme|Out-Null}
 ConvertTo-Json -InputObject @($taskChecks) -Depth 4|Set-Content android/build/ui-polish-qa/motion-device-smoke.json -Encoding UTF8
}
