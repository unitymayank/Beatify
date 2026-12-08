; Beatify for Windows - per-user installer (wizard), builds without wine
!define APPNAME "Beatify"
!define VERSION "1.0.18"
!define PUBLISHER "Mayank Anuragi"
!define APPDIR "$LOCALAPPDATA\Programs\Beatify"
!define UNINSTKEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\Beatify"

!include "MUI2.nsh"

Name "${APPNAME}"
OutFile "Beatify-${VERSION}-Setup.exe"
Unicode true
RequestExecutionLevel user
InstallDir "${APPDIR}"
InstallDirRegKey HKCU "${UNINSTKEY}" "InstallLocation"
ShowInstDetails show
ShowUnInstDetails show
SetCompressor zlib

VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "${APPNAME}"
VIAddVersionKey "CompanyName" "${PUBLISHER}"
VIAddVersionKey "FileDescription" "${APPNAME} Setup"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "ProductVersion" "${VERSION}"

!define MUI_ABORTWARNING
!define MUI_FINISHPAGE_RUN "$INSTDIR\Beatify.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Launch Beatify"
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

Section "Install"
  SetOutPath "$INSTDIR"
  ; close a running copy so files can be replaced during in-place upgrade
  ExecWait 'taskkill /F /IM Beatify.exe' $0
  Sleep 800
  File /r "/tmp/b/desktop/dist/win-unpacked\*.*"

  CreateDirectory "$SMPROGRAMS\Beatify"
  CreateShortcut "$SMPROGRAMS\Beatify\Beatify.lnk" "$INSTDIR\Beatify.exe"
  CreateShortcut "$SMPROGRAMS\Beatify\Uninstall Beatify.lnk" "$INSTDIR\Uninstall Beatify.exe"
  CreateShortcut "$DESKTOP\Beatify.lnk" "$INSTDIR\Beatify.exe"

  WriteUninstaller "$INSTDIR\Uninstall Beatify.exe"

  WriteRegStr HKCU "${UNINSTKEY}" "DisplayName" "${APPNAME}"
  WriteRegStr HKCU "${UNINSTKEY}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UNINSTKEY}" "Publisher" "${PUBLISHER}"
  WriteRegStr HKCU "${UNINSTKEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTKEY}" "DisplayIcon" "$INSTDIR\Beatify.exe"
  WriteRegStr HKCU "${UNINSTKEY}" "UninstallString" "$INSTDIR\Uninstall Beatify.exe"
  WriteRegDWORD HKCU "${UNINSTKEY}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTKEY}" "NoRepair" 1
SectionEnd

Section "Uninstall"
  ExecWait 'taskkill /F /IM Beatify.exe' $0
  Sleep 800
  RMDir /r "$INSTDIR"
  RMDir /r "$SMPROGRAMS\Beatify"
  Delete "$DESKTOP\Beatify.lnk"
  DeleteRegKey HKCU "${UNINSTKEY}"
  ; user data (library, settings, stream cache) under %APPDATA%\beatify is kept
SectionEnd
