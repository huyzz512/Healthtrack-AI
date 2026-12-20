param([ValidateSet('standard','large')][string]$Layout='standard',[ValidateSet('light','dark')][string]$Mode='light',[ValidateSet('0','1')][string]$AnimationScale='1')
$taskSource=Get-Content android/qa/ui-polish-device-qa.ps1 -Raw -Encoding UTF8
. ([scriptblock]::Create($taskSource.Substring(0,$taskSource.IndexOf('$qaOriginalFont=')))) -Layout $Layout -Mode $Mode
$taskFont=(Invoke-QAdb shell settings get system font_scale).Trim()
$taskDensity=(Invoke-QAdb shell wm density)-join ''
$taskNight=(Invoke-QAdb shell cmd uimode night)-join ''
$taskAnimation=(Invoke-QAdb shell settings get global animator_duration_scale).Trim()
$taskResult=[ordered]@{Mode=$Mode;Layout=$Layout;AnimationScale=$AnimationScale;Passed=$false}
function P-SwipeContent($Tree){
 $taskScrollable=$Tree.SelectNodes('//node[@scrollable="true" and @class!="android.widget.HorizontalScrollView"]')|Select-Object -Last 1
 $taskBounds=Q-Bounds $taskScrollable
 if(-not $taskBounds){throw 'No vertical content viewport for swipe'}
 $taskX=[int]($taskBounds.Left+20)
 $taskHeight=$taskBounds.Bottom-$taskBounds.Top
 $taskFrom=[int]($taskBounds.Top+$taskHeight*.8)
 $taskTo=[int]($taskFrom-[Math]::Min(500,$taskHeight*.45))
 Invoke-QAdb shell input swipe $taskX $taskFrom $taskX $taskTo 650|Out-Null
}
function Q-Open([string]$Label){
 for($taskAttempt=0;$taskAttempt -lt 60;$taskAttempt++){
  $taskTree=Read-QUi
  $taskNode=Q-Node $taskTree $Label
  if($taskNode){$taskBounds=Q-Bounds $taskNode;Invoke-QAdb shell input tap ([int]$taskBounds.X) ([int]$taskBounds.Y)|Out-Null;Start-Sleep -Milliseconds 500;return}
  P-SwipeContent $taskTree
 }
 throw "Cannot reach navigation label: $Label"
}
function P-Reveal([string]$Label){
 for($attempt=0;$attempt -lt 22;$attempt++){
  $taskTree=Read-QUi
  if(Q-Node $taskTree $Label){return}
  P-SwipeContent $taskTree
 }
 throw "Content not reachable: $Label"
}
function P-Shot([string]$Name){
 $taskShotTree=Read-QUi
 $taskShotTree.Save((Join-Path (Get-Location) ('android/build/ui-polish-qa/motion-'+$Mode+'-'+$Layout+'-'+$Name+'.xml')))
 Start-Sleep -Milliseconds 400
 Shot-Q ('motion-'+$Mode+'-'+$Layout+'-'+$Name)
}
try{
 Invoke-QAdb shell settings put global animator_duration_scale $AnimationScale|Out-Null
 Invoke-QAdb shell wm density $(if($Layout -eq 'large'){540}else{480})|Out-Null
 Invoke-QAdb shell settings put system font_scale $(if($Layout -eq 'large'){'2.0'}else{'1.0'})|Out-Null
 Invoke-QAdb shell cmd uimode night $(if($Mode -eq 'dark'){'yes'}else{'no'})|Out-Null
 Q-Home;P-Shot 'welcome-1'
 Q-Open 'Tiếp tục';P-Shot 'welcome-2'
 Q-Open 'Tiếp tục';P-Shot 'welcome-3'
 Q-Open 'Bắt đầu';P-Shot 'consent'
 Q-Open 'Đồng ý trải nghiệm AI mẫu';P-Shot 'home';P-Reveal 'Điểm sức khỏe hôm nay';P-Shot 'hero';P-Reveal 'Bước chân';P-Shot 'metrics'
 Q-Open 'Hôm nay';P-Shot 'today'
 Q-Open 'Phân tích';Q-Open 'Tháng';P-Shot 'analytics-month'
 Q-Open 'Năm';P-Shot 'analytics-year'
 Q-Open 'Hồ sơ';P-Shot 'profile'
 Q-Open 'Tổng quan';Q-Open 'Thêm bản ghi';P-Shot 'add'
 Q-Open 'Nước';P-Shot 'water-form';Q-Open '+250 ml'
 $taskResult.AddWater=$true
 Q-Open 'Thêm bản ghi';Q-Open 'Tâm trạng';P-Reveal 'Lo lắng';P-Shot 'mood-form'
 Q-Open 'Lo lắng';Q-Open 'Lưu bản ghi'
 $taskResult.AddMood=$true
 Q-Open 'Thêm bản ghi';Q-Open 'Cân nặng';P-Shot 'weight-form'
 Invoke-QAdb shell input keyevent 4|Out-Null
 Q-Open 'Gửi tin nhắn'
 Q-Open 'Một bài thở ngắn'
 Start-Sleep -Milliseconds 1500
 P-Shot 'chat'
 $taskResult.LocalChat=$true
 Q-Open 'Quay lại';Q-Open 'Hồ sơ';Q-Open 'Ngoại tuyến';Q-Open 'Tổng quan';P-Shot 'offline'
 $taskTree=Read-QUi
 if(-not (Q-Node $taskTree 'Bạn đang ngoại tuyến')){throw 'Offline banner absent'}
 if($taskTree.SelectNodes('//node')|Where-Object {$_.text -eq 'Chưa tải được'}){throw 'Technical error leaked into a metric'}
 $taskResult.Offline=$true
 Q-Open 'Thử lại'
 Q-Open 'Hồ sơ';Q-Open 'Trống';Q-Open 'Tổng quan';P-Reveal 'Một khởi đầu nhẹ nhàng';P-Shot 'empty'
 if(-not (Q-Node (Read-QUi) 'Một khởi đầu nhẹ nhàng')){throw 'Empty state absent'}
 $taskResult.Empty=$true
 Q-Open 'Làm mới'
 $taskResult.Passed=$true
}catch{
 $taskResult.Error=$_.Exception.Message
 P-Shot 'failure'
}finally{
 if($taskDensity -match 'Override density: (\d+)'){Invoke-QAdb shell wm density $Matches[1]|Out-Null}else{Invoke-QAdb shell wm density reset|Out-Null}
 Invoke-QAdb shell settings put system font_scale $taskFont|Out-Null
 Invoke-QAdb shell cmd uimode night $(if($taskNight -match 'yes'){'yes'}else{'no'})|Out-Null
 if($taskAnimation -eq 'null'){Invoke-QAdb shell settings delete global animator_duration_scale|Out-Null}else{Invoke-QAdb shell settings put global animator_duration_scale $taskAnimation|Out-Null}
 $taskResult|ConvertTo-Json|Set-Content ('android/build/ui-polish-qa/motion-'+$Mode+'-'+$Layout+'.json') -Encoding UTF8
 $taskResult|ConvertTo-Json -Compress
}
