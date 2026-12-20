param([string]$Directory='android/build/ui-polish-qa')
$ErrorActionPreference='Stop'
function Bounds($Node){
 if($Node.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]'){
  return @([int]$Matches[1],[int]$Matches[2],[int]$Matches[3],[int]$Matches[4])
 }
 return $null
}
$candidates=@();$checked=0;$clipped=0;$files=@(Get-ChildItem $Directory -Filter 'motion-*.xml')
foreach($file in $files){
 $density=if($file.Name -match '-large-'){3.375}else{3.0}
 $tree=[xml](Get-Content -LiteralPath $file.FullName -Raw -Encoding UTF8)
 foreach($node in $tree.SelectNodes('//node[@package="com.healthtrackai.app" and @enabled="true" and @clickable="true"]')){
  $b=Bounds $node
  if(-not $b){continue}
  $isClipped=$false
  foreach($ancestor in $node.SelectNodes('ancestor::node[@scrollable="true"]')){
   $a=Bounds $ancestor
   if($a -and ($b[0] -le $a[0] -or $b[1] -le $a[1] -or $b[2] -ge $a[2] -or $b[3] -ge $a[3])){$isClipped=$true}
  }
  if($isClipped){$clipped++;continue}
  $checked++
  if(($b[2]-$b[0]) -lt (48*$density-2) -or ($b[3]-$b[1]) -lt (48*$density-2)){
   $label=(@($node)+@($node.SelectNodes('.//node'))|ForEach-Object {$_.text;$_.'content-desc'}|Where-Object {$_}) -join ' '
   $candidates += [pscustomobject]@{Screen=$file.Name;Label=$label;Bounds=$node.bounds}
  }
 }
}
$result=[pscustomobject]@{Hierarchies=$files.Count;FullyVisibleInteractiveNodes=$checked;ViewportEdgeNodesExcluded=$clipped;UndersizedCandidates=$candidates}
$result|ConvertTo-Json -Depth 6
if($candidates.Count -gt 0){exit 1}
