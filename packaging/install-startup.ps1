# Starts StudyKeep in the tray every time you sign in to Windows, so reminders pop up
# even when the window is closed. Run once, after installing StudyKeep:
#   powershell -ExecutionPolicy Bypass -File packaging\install-startup.ps1
# To undo: delete StudyKeep.lnk from the Startup folder (Win+R, shell:startup).
$ErrorActionPreference = "Stop"

$candidates = @(
    (Join-Path $env:LOCALAPPDATA "StudyKeep\StudyKeep.exe"),          # per-user install (the default)
    (Join-Path $env:ProgramFiles "StudyKeep\StudyKeep.exe"),
    (Join-Path $PSScriptRoot "..\dist\StudyKeep\StudyKeep.exe")       # portable build
)
$exe = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $exe) { throw "StudyKeep.exe not found. Install StudyKeep first (or run build-installer.bat)." }

$startup = [Environment]::GetFolderPath("Startup")
$shell = New-Object -ComObject WScript.Shell
$lnk = $shell.CreateShortcut((Join-Path $startup "StudyKeep.lnk"))
$lnk.TargetPath = (Resolve-Path $exe).Path
$lnk.Arguments = "--background"          # straight to the tray when already signed in
$lnk.WorkingDirectory = Split-Path (Resolve-Path $exe).Path
$lnk.Save()
Write-Host "StudyKeep will start in the tray at sign-in. Shortcut: $startup\StudyKeep.lnk"
