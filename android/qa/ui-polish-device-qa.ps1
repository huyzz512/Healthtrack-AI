param(
 [ValidateSet('light','dark')][string]$Mode='light',
 [ValidateSet('standard','large')][string]$Layout='standard',
 [ValidateSet('overview','quick-add','nutrition','activity','medical','mood','account','ai','profile','analytics','today','reports')][string[]]$Screens=@('overview','quick-add','nutrition','activity','medical','mood','account','ai','profile','analytics','today','reports')
)
$ErrorActionPreference='Stop'

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$adbTask = 'E:\App\LDPlayer\LDPlayer9\adb.exe'
function Invoke-QAdb { $ErrorActionPreference="Continue"; & $adbTask -s 127.0.0.1:5555 @args }
function Read-QUi {
 $remoteTask = '/data/local/tmp/healthtrack-ui-' + [guid]::NewGuid().ToString('N') + '.xml'
 try {
  for ($attemptTask = 0; $attemptTask -lt 3; $attemptTask++) {
   Invoke-QAdb shell uiautomator dump $remoteTask 2>$null | Out-Null
   $rawTask = (Invoke-QAdb exec-out cat $remoteTask 2>$null) -join ""
   if ($rawTask.Contains('<?xml')) { return [xml]$rawTask.Substring($rawTask.IndexOf('<?xml')) }
   Start-Sleep -Seconds 1
  }
  throw 'No hierarchy after retries'
 } finally { if ($remoteTask -match '^/data/local/tmp/healthtrack-ui-[a-f0-9]{32}\.xml$') { Invoke-QAdb shell rm -f $remoteTask 2>$null | Out-Null } }
}
function Tap-QText([string]$labelTask) {
 $xmlTask = Read-QUi
 $nodeTask = $xmlTask.SelectNodes('//node') | Where-Object { $_.package -eq 'com.healthtrackai.app' -and ($_.text -ceq $labelTask -or $_.'content-desc' -ceq $labelTask) } | Select-Object -Last 1
 if ($null -eq $nodeTask) { throw "Navigation absent: $labelTask" }
 if ($nodeTask.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
  $tapXTask = [int](([int]$Matches[1]+[int]$Matches[3])/2)
  $tapYTask = [int](([int]$Matches[2]+[int]$Matches[4])/2)
  Invoke-QAdb shell input tap $tapXTask $tapYTask | Out-Null
  Start-Sleep -Milliseconds 900
 }
}
function Shot-Q([string]$nameTask) {
 $shotTask = "E:\project\HealthAI\Healthtrack-AI\android\build\ui-polish-qa\$nameTask.png"
 cmd.exe /d /c "$adbTask -s 127.0.0.1:5555 exec-out screencap -p > $shotTask"
}

[xml]$qaResources=Get-Content 'android/app/src/main/res/values/strings.xml' -Raw -Encoding UTF8
function Q-String([string]$Name) { return $qaResources.SelectSingleNode("/resources/string[@name='$Name']").InnerText }
function Q-Bounds($Node) {
 if($Node -and $Node.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]'){
  return [pscustomobject]@{Left=[int]$Matches[1];Top=[int]$Matches[2];Right=[int]$Matches[3];Bottom=[int]$Matches[4];X=([int]$Matches[1]+[int]$Matches[3])/2;Y=([int]$Matches[2]+[int]$Matches[4])/2}
 }
 return $null
}
function Q-Node($Xml,[string]$Label) {
 return $Xml.SelectNodes('//node')|Where-Object {$_.package -eq 'com.healthtrackai.app' -and ($_.text -ceq $Label -or $_.'content-desc' -ceq $Label)}|Where-Object {$q=Q-Bounds $_;$q -and $q.Right -gt $q.Left -and $q.Y -gt 90 -and $q.Y -lt 1895}|Sort-Object { (Q-Bounds $_).Y }|Select-Object -Last 1
}
function Q-Open([string]$Label) {
 for($qaAttempt=0;$qaAttempt -lt 22;$qaAttempt++){
  $qaNode=Q-Node (Read-QUi) $Label
  if($qaNode){$qaBounds=Q-Bounds $qaNode;Invoke-QAdb shell input tap ([int]$qaBounds.X) ([int]$qaBounds.Y)|Out-Null;Start-Sleep -Milliseconds 500;return}
  Invoke-QAdb shell input swipe 20 1520 20 680 300|Out-Null
 }
 throw "Cannot reach navigation label: $Label"
}
function Q-Home {
 Invoke-QAdb shell am force-stop com.healthtrackai.app|Out-Null
 Invoke-QAdb shell am start -n com.healthtrackai.app/.MainActivity|Out-Null
 Start-Sleep -Milliseconds 4000
}
function Q-Profile {Q-Open 'Hồ sơ'}
function Q-ScrollToBottom {
 $qaPreviousSignature=$null
 for($qaEndAttempt=0;$qaEndAttempt -lt 8;$qaEndAttempt++){
  1..12|ForEach-Object {Invoke-QAdb shell input swipe 20 1510 20 650 200|Out-Null}
  Start-Sleep -Milliseconds 250
  $qaEndTree=Read-QUi
  $qaSignature=($qaEndTree.SelectNodes('//node')|Where-Object {$_.package -eq 'com.healthtrackai.app'}|ForEach-Object {$_.text+'|'+$_.'content-desc'+'|'+$_.bounds}) -join ';'
  if($qaSignature -eq $qaPreviousSignature){return}
  $qaPreviousSignature=$qaSignature
 }
 throw 'Could not confirm the list reached its end'
}
$qaOriginalFont=(Invoke-QAdb shell settings get system font_scale).Trim()
$qaOriginalAnimation=(Invoke-QAdb shell settings get global animator_duration_scale).Trim()
$qaOriginalNight=(Invoke-QAdb shell cmd uimode night) -join ''
$qaOriginalDensity=(Invoke-QAdb shell wm density) -join ''
$qaResults=@()
try {
 Invoke-QAdb reverse tcp:3001 tcp:3000|Out-Null
 Invoke-QAdb shell settings put global animator_duration_scale 0|Out-Null
 if($Layout -eq 'large'){Invoke-QAdb shell wm density 540|Out-Null;Invoke-QAdb shell settings put system font_scale 2.0|Out-Null;$qaScale=3.375}
 else {Invoke-QAdb shell wm density reset|Out-Null;Invoke-QAdb shell settings put system font_scale 1.0|Out-Null;$qaScale=3.0}
 if($Mode -eq 'dark'){Invoke-QAdb shell cmd uimode night yes|Out-Null}else{Invoke-QAdb shell cmd uimode night no|Out-Null}
 foreach($qaScreen in $Screens){
  try {
   Q-Home
   $qaExpected=$null
   switch($qaScreen){
    'quick-add' {Q-Open (Q-String 'ui_overview_quick_add_action');$qaExpected=Q-String 'ui_overview_quick_add'}
    'nutrition' {Q-Open (Q-String 'ui_overview_quick_add_action');Q-Open (Q-String 'polish_quick_food');$qaExpected=Q-String 'analysis_nutrition'}
    'mood' {Q-Open (Q-String 'ui_overview_quick_add_action');Q-Open (Q-String 'polish_quick_mood');$qaExpected=Q-String 'analysis_mood'}
    'activity' {Q-Open (Q-String 'ui_overview_activity');$qaExpected=Q-String 'polish_activity_title'}
    'medical' {Q-Profile;Q-Open (Q-String 'ui_overview_medical_records');$qaExpected=Q-String 'ui_overview_medical_records'}
    'account' {Q-Profile;Q-Open (Q-String 'profile_account_action');$qaExpected=Q-String 'profile_account_action'}
    'profile' {Q-Profile}
    'reports' {Q-Profile;Q-Open (Q-String 'report_title');$qaExpected=Q-String 'report_title'}
    'ai' {Q-Open (Q-String 'ui_overview_details');$qaExpected=Q-String 'ui_ai_title'}
    'analytics' {Q-Open (Q-String 'ui_overview_analytics');$qaExpected=Q-String 'analysis_title'}
    'today' {Q-Open 'Hôm nay'}
   }
   Start-Sleep -Milliseconds 700
   $qaTree=Read-QUi
   if($qaExpected -and -not (Q-Node $qaTree $qaExpected)){throw "Expected screen title absent: $qaExpected"}
   $qaTag='polish-'+$Mode+'-'+$Layout+'-'+$qaScreen
   Shot-Q $qaTag
   $qaExtra=@{}
   if($qaScreen -in @('overview','today','analytics','reports')){
    Invoke-QAdb shell input swipe 540 650 540 1330 500|Out-Null
    Start-Sleep -Milliseconds 700
    $qaExtra.RefreshGesture=$true
   }
   if($qaScreen -eq 'mood'){
    $qaFound=$false
    for($qaScroll=0;$qaScroll -lt 18;$qaScroll++){
     $qaTree=Read-QUi
     $qaOption=Q-Node $qaTree (Q-String 'polish_mood_anxious')
     $qaSave=Q-Node $qaTree 'Lưu cảm xúc'
     if($qaOption -and $qaSave){
      $qaCard=$qaOption.SelectSingleNode('ancestor-or-self::node[@clickable="true"][1]')
      $qaOptionBounds=Q-Bounds $qaCard;$qaSaveBounds=Q-Bounds $qaSave
      $qaMinimumHeight=if($Layout -eq 'large'){76*$qaScale}else{100*$qaScale}
      if($qaOptionBounds -and $qaOptionBounds.Bottom -lt $qaSaveBounds.Top-50 -and $qaOptionBounds.Top -gt 350 -and ($qaOptionBounds.Bottom-$qaOptionBounds.Top) -ge $qaMinimumHeight){$qaFound=$true;break}
     }
     Invoke-QAdb shell input swipe 20 1450 20 780 300|Out-Null
     Start-Sleep -Milliseconds 300
    }
    if(-not $qaFound){throw ('Fifth mood cannot be fully scrolled above save bar: card=' + ($qaOptionBounds|ConvertTo-Json -Compress) + ', save=' + ($qaSaveBounds|ConvertTo-Json -Compress))}
    Shot-Q ($qaTag+'-fifth')
    $qaExtra.FifthMoodAboveSave=$true
   }
   if($qaScreen -eq 'account'){
    Q-Open (Q-String 'back')
    $qaExtra.BackArrowWorks=$null -ne (Q-Node (Read-QUi) 'Hồ sơ')
    if(-not $qaExtra.BackArrowWorks){throw 'Account arrow did not return to dashboard'}
   }
   if($qaScreen -eq 'nutrition'){
    for($qaScroll=0;$qaScroll -lt 18;$qaScroll++){
     $qaSummary=Q-Node (Read-QUi) (Q-String 'polish_food_total')
     $qaSummaryBounds=Q-Bounds $qaSummary
     if($qaSummaryBounds -and $qaSummaryBounds.Top -ge $(if($Layout -eq 'large'){600}else{350}) -and $qaSummaryBounds.Bottom -lt 1150){break}
     Invoke-QAdb shell input swipe 20 1450 20 1100 250|Out-Null
    }
    if($qaSummaryBounds){Shot-Q ($qaTag+'-summary')}
   }
   if($qaScreen -in @('nutrition','medical','activity')){
    Q-ScrollToBottom
    Shot-Q ($qaTag+'-bottom')
    $qaExtra.BottomReached=$true
   }
   if($qaScreen -eq 'profile'){
    for($qaScroll=0;$qaScroll -lt 10;$qaScroll++){
     $qaTree=Read-QUi
     if(Q-Node $qaTree '12/04/2000'){$qaExtra.BirthdayLocalized=$true;break}
     Invoke-QAdb shell input swipe 20 1460 20 760 250|Out-Null
    }
    if(-not $qaExtra.BirthdayLocalized){throw 'Localized birthday not reachable'}
    Shot-Q ($qaTag+'-details')
   }
   if($qaScreen -eq 'analytics'){
    for($qaScroll=0;$qaScroll -lt 24;$qaScroll++){
     $qaTree=Read-QUi
     $qaChart=$qaTree.SelectNodes('//node')|Where-Object {$_.'content-desc' -like 'Biểu đồ*'}|Select-Object -First 1
     $qaChartBounds=Q-Bounds $qaChart
     if($qaChartBounds -and $qaChartBounds.Bottom-$qaChartBounds.Top -gt 150 -and $qaChartBounds.Y -lt 1550){break}
     Invoke-QAdb shell input swipe 20 1470 20 800 250|Out-Null
    }
    if(-not $qaChartBounds){throw 'Analytics chart not reachable'}
    if($qaChartBounds){
     Invoke-QAdb shell input tap ([int]($qaChartBounds.Left+($qaChartBounds.Right-$qaChartBounds.Left)*0.25)) ([int]$qaChartBounds.Y)|Out-Null
     $qaExtra.ChartTouchSelection=$true
     Shot-Q ($qaTag+'-chart')
    }
   }
   $qaResults += [pscustomobject]@{Screen=$qaScreen;Mode=$Mode;Layout=$Layout;Passed=$true;Checks=$qaExtra}
   [pscustomobject]@{Screen=$qaScreen;Mode=$Mode;Layout=$Layout;Passed=$true}|ConvertTo-Json -Compress
  } catch {
   $qaResults += [pscustomobject]@{Screen=$qaScreen;Mode=$Mode;Layout=$Layout;Passed=$false;Reason=$_.Exception.Message}
   [pscustomobject]@{Screen=$qaScreen;Passed=$false;Reason=$_.Exception.Message}|ConvertTo-Json -Compress
   Shot-Q ('polish-'+$Mode+'-'+$Layout+'-'+$qaScreen+'-failure')
  }
 }
} finally {
 if($qaOriginalDensity -match 'Override density: (\d+)'){Invoke-QAdb shell wm density $Matches[1]|Out-Null}else{Invoke-QAdb shell wm density reset|Out-Null}
 Invoke-QAdb shell settings put system font_scale $qaOriginalFont|Out-Null
 if($qaOriginalNight -match 'yes'){Invoke-QAdb shell cmd uimode night yes|Out-Null}else{Invoke-QAdb shell cmd uimode night no|Out-Null}
 if($qaOriginalAnimation -eq 'null'){Invoke-QAdb shell settings delete global animator_duration_scale|Out-Null}else{Invoke-QAdb shell settings put global animator_duration_scale $qaOriginalAnimation|Out-Null}
 $qaResultsPath='android/build/ui-polish-qa/'+$Mode+'-'+$Layout+'-results.json'
 if(Test-Path -LiteralPath $qaResultsPath){
  function Q-Flatten($Items) { foreach($qaItem in $Items){if($qaItem -is [array]){Q-Flatten $qaItem}else{$qaItem}} }
  $qaParsed=Get-Content -LiteralPath $qaResultsPath -Raw -Encoding UTF8|ConvertFrom-Json
  $qaPrevious=@(Q-Flatten $qaParsed)|Where-Object {$_.Screen -notin $Screens}
  $qaResults=@($qaPrevious)+@($qaResults)
 }
 ConvertTo-Json -InputObject @($qaResults) -Depth 6|Set-Content -LiteralPath $qaResultsPath -Encoding UTF8
}
