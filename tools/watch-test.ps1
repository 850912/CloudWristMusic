param(
    [ValidateSet('connect','install','capture','logs','authorize','tap','scroll','back','restart')]
    [string]$Action = 'capture',
    [string]$Device = '192.168.1.25:35975',
    [string]$Name = 'watch',
    [string]$Label = '',
    [int]$Scroll = 1
)
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent
$properties = Get-Content -LiteralPath (Join-Path $project 'local.properties')
$sdkLine = $properties | Where-Object { $_ -like 'sdk.dir=*' } | Select-Object -First 1
$sdk = $sdkLine.Substring(8).Replace('\:', ':').Replace('\\', '\')
$adb = Join-Path $sdk 'platform-tools\adb.exe'
if (!(Test-Path -LiteralPath $adb)) { throw "Android SDK adb missing: $adb" }
function Invoke-Adb([string[]]$Arguments) {
    & $adb -s $Device @Arguments
    if ($LASTEXITCODE -ne 0) { throw "adb failed: $Arguments" }
}
switch ($Action) {
    'restart' {
        Invoke-Adb @('shell','am','force-stop','com.cloudwrist.music')
        Invoke-Adb @('shell','input','keyevent','KEYCODE_WAKEUP')
        Invoke-Adb @('shell','am','start','-n','com.cloudwrist.music/.MainActivity')
    }
    'back' {
        Invoke-Adb @('shell','input','keyevent','KEYCODE_WAKEUP')
        Invoke-Adb @('shell','am','start','-n','com.cloudwrist.music/.MainActivity')
        Invoke-Adb @('shell','input','keyevent','KEYCODE_BACK')
    }
    'scroll' {
        Invoke-Adb @('shell','input','keyevent','KEYCODE_WAKEUP')
        Invoke-Adb @('shell','am','start','-n','com.cloudwrist.music/.MainActivity')
        Start-Sleep -Milliseconds 900
        for ($i=0; $i -lt [Math]::Abs($Scroll); $i++) {
            if ($Scroll -gt 0) { Invoke-Adb @('shell','input','swipe','420','330','420','100','800') }
            else { Invoke-Adb @('shell','input','swipe','420','100','420','330','800') }
            Start-Sleep -Milliseconds 600
        }
    }
    'tap' {
        Invoke-Adb @('shell','input','keyevent','KEYCODE_WAKEUP')
        Invoke-Adb @('shell','am','start','-n','com.cloudwrist.music/.MainActivity')
        Start-Sleep -Milliseconds 900
        Invoke-Adb @('shell','uiautomator','dump','/sdcard/test-tap.xml')
        $output = Join-Path $project 'test-artifacts'
        New-Item -ItemType Directory -Force -Path $output | Out-Null
        Invoke-Adb @('pull','/sdcard/test-tap.xml',(Join-Path $output 'test-tap.xml'))
        [xml]$tree = Get-Content -Raw -LiteralPath (Join-Path $output 'test-tap.xml')
        $node = $tree.SelectNodes('//node') | Where-Object { $_.package -eq 'com.cloudwrist.music' -and ($_.text -eq $Label -or $_.'content-desc' -eq $Label) } | Select-Object -First 1
        if (!$node) { throw "Control not visible: $Label" }
        $coords = [regex]::Matches($node.bounds, '\d+') | ForEach-Object { [int]$_.Value }
        Invoke-Adb @('shell','input','tap',([int](($coords[0]+$coords[2])/2)).ToString(),([int](($coords[1]+$coords[3])/2)).ToString())
    }
    'connect' { & $adb connect $Device; if ($LASTEXITCODE -ne 0) { throw 'Connection failed' } }
    'install' {
        Invoke-Adb @('install','-r',(Join-Path $project 'app\build\outputs\apk\debug\app-debug.apk'))
        Invoke-Adb @('shell','am','start','-n','com.cloudwrist.music/.MainActivity')
    }
    'capture' {
        if ($Name -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Use a simple capture name' }
        $output = Join-Path $project 'test-artifacts'
        New-Item -ItemType Directory -Force -Path $output | Out-Null
        Invoke-Adb @('shell','input','keyevent','KEYCODE_WAKEUP')
        Invoke-Adb @('shell','uiautomator','dump',"/sdcard/$Name.xml")
        Invoke-Adb @('pull',"/sdcard/$Name.xml",(Join-Path $output "$Name.xml"))
        Invoke-Adb @('shell','screencap','-p',"/sdcard/$Name.png")
        Invoke-Adb @('pull',"/sdcard/$Name.png",(Join-Path $output "$Name.png"))
    }
    'logs' {
        $appPid = (& $adb -s $Device shell pidof com.cloudwrist.music).Trim()
        if (!$appPid) { throw 'Launch the app before collecting its logs' }
        Invoke-Adb @('logcat','-d',"--pid=$appPid",'-t','300','-v','threadtime')
    }
    'authorize' { Invoke-Adb @('shell','cmd','notification','allow_listener','com.cloudwrist.music/com.cloudwrist.music.remote.CloudSessionListenerService') }
}
