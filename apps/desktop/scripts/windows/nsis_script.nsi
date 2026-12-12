; Set search path
!addincludedir "${__FILEDIR__}"

; Installer initial constants
!define PRODUCT_NAME "NexView"
!define PRODUCT_VERSION "${VERSION}"
!define PRODUCT_VERSION_NUMERIC "${VERSION_NUMERIC}"
!define PRODUCT_PUBLISHER "NexView"
!define APP_NAME "NexView"
!define UNINSTALL_REG_KEY "NexView"
!define PRODUCT_SERVICE_NAME "NexViewService"

; Installer icon path
!define MUI_ICON "${__FILEDIR__}\..\..\resources\windows\nexview.ico"
!define MUI_UNICON "${__FILEDIR__}\..\..\resources\windows\nexview.ico"

; Compression settings
SetCompressor /FINAL lzma

; Request admin privileges (needed to write HKLM)
RequestExecutionLevel admin

; ------ MUI Modern UI Definition ------
!include "MUI.nsh"
!define MUI_ABORTWARNING
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES

; Add run-after-install option
!define MUI_FINISHPAGE_RUN
!define MUI_FINISHPAGE_RUN_TEXT "Run ${PRODUCT_NAME}"
!define MUI_FINISHPAGE_RUN_FUNCTION LaunchApp

!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_LANGUAGE "SimpChinese"
!insertmacro MUI_RESERVEFILE_INSTALLOPTIONS
; ------ End of MUI Definition ------

; Include LogicLib for process handling
!include "LogicLib.nsh"
!include "FileFunc.nsh"
Var UpdateMode

Function .onInit
    ${GetParameters} $0
    ClearErrors
    ${GetOptions} $0 "/NEXVIEW_UPDATE" $1
    StrCpy $UpdateMode 0
    ${IfNot} ${Errors}
        StrCpy $UpdateMode 1
    ${EndIf}
FunctionEnd

Name "${PRODUCT_NAME} ${PRODUCT_VERSION}"
!ifdef NEXVIEW_SIGNTOOL
    OutFile "${NEXVIEW_STAGED_OUTPUT}"
    !uninstfinalize '"${NEXVIEW_SIGNTOOL}" sign ${NEXVIEW_CERT_STORE} /sha1 ${NEXVIEW_SIGNER} /fd SHA256 /tr "${NEXVIEW_TIMESTAMP}" /td SHA256 "%1"' = 0
    !uninstfinalize '"${NEXVIEW_SIGNTOOL}" verify /pa /tw "%1"' = 0
!else
    OutFile "nexview-win-x64-${PRODUCT_VERSION}.exe"
!endif
VIProductVersion "${PRODUCT_VERSION_NUMERIC}"
VIAddVersionKey /LANG=2052 "CompanyName" "${PRODUCT_PUBLISHER}"
VIAddVersionKey /LANG=2052 "FileDescription" "${PRODUCT_NAME} Installer"
VIAddVersionKey /LANG=2052 "FileVersion" "${PRODUCT_VERSION}"
VIAddVersionKey /LANG=2052 "LegalCopyright" "Copyright (C) NexView"
VIAddVersionKey /LANG=2052 "OriginalFilename" "nexview-win-x64-v${PRODUCT_VERSION}.exe"
VIAddVersionKey /LANG=2052 "ProductName" "${PRODUCT_NAME}"
VIAddVersionKey /LANG=2052 "ProductVersion" "${PRODUCT_VERSION}"
InstallDir "$PROGRAMFILES64\${PRODUCT_NAME}"
InstallDirRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "InstallLocation"
ShowInstDetails show

Section "MainSection"
    ; The updater has already coordinated shutdown. Never kill unrelated
    ; instances by name during an unattended upgrade.
    ${If} $UpdateMode = 1
        Goto installApp
    ${EndIf}
    ; Check if NexView is running
    StrCpy $1 "NexView.exe"

    nsProcess::_FindProcess "$1"
    Pop $R0
    ${If} $R0 = 0  ;
        MessageBox MB_ICONQUESTION|MB_YESNO "NexView is running. Do you want to close it and continue the installation?" IDYES closeApp IDNO cancelInstall
    ${Else}
        Goto installApp
    ${EndIf}

closeApp:
    nsProcess::_KillProcess "$1"
    Pop $R0
    Sleep 500
    Goto installApp

cancelInstall:
    SetDetailsPrint both
    MessageBox MB_ICONEXCLAMATION|MB_OK "Installation has been aborted."
    Abort

installApp:
    Call StopInstalledService

write_files:
    SetOutPath "$INSTDIR"
    ; The release determines file versions, independent of timestamps.
    SetOverwrite on

    ; Main application executable path
    File "..\..\..\..\build\windows\x64\release\NexView.exe"
    File "..\..\..\..\libs\update\ZSTD-LICENSE"
    File "..\..\..\..\build\windows\x64\release\NexViewUpdater.exe"
    ; Bundle service-side binaries required by the Windows service flow
    File "..\..\..\..\build\windows\x64\release\NexViewService.exe"
    File "..\..\..\..\build\windows\x64\release\NexViewSessionHelper.exe"
    File "..\..\..\..\build\windows\x64\release\NexViewPrivacyCursor.exe"
    File "..\..\..\..\build\windows\x64\release\NexViewPrivacyWindow.dll"
    ; Require the Slint runtime so an incomplete build cannot be packaged.
    File "..\..\..\..\build\windows\x64\release\slint_cpp.dll"
    File "..\..\..\..\build\windows\x64\release\OPEN-SOURCE-NOTICES.txt"
    ; Only package known runtime DLLs from the shared build directory.
    File "..\..\..\..\build\windows\x64\release\wgc_plugin.dll"
    ; Amyuni usbmmidd_v2 virtual display driver for headless hosts. xmake
    ; copies apps\desktop\resources\windows\usbmmidd_v2 into the release
    ; output directory after building nexview; its License.txt ships with it.
    SetOutPath "$INSTDIR\usbmmidd_v2"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\deviceinstaller.exe"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\deviceinstaller64.exe"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\idd_instructions.txt"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\License.txt"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\usbmmidd.bat"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\usbmmidd.cat"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\usbmmIdd.inf"
    SetOutPath "$INSTDIR\usbmmidd_v2\Win32"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\Win32\usbmmIdd.dll"
    SetOutPath "$INSTDIR\usbmmidd_v2\x64"
    File "..\..\..\..\build\windows\x64\release\usbmmidd_v2\x64\usbmmIdd.dll"
    SetOutPath "$INSTDIR"

    Call RegisterInstalledService

    ; Import the previous user's startup preference after installing service
    ; binaries. The migration CLI also runs during a silent updater install.
    ClearErrors
    ExecWait '"$INSTDIR\NexView.exe" --autostart-migrate' $0
    ${If} ${Errors}
    ${OrIf} $0 != 0
        DetailPrint "NexView will retry auto-start migration on the next launch."
        IfSilent +2
        MessageBox MB_ICONEXCLAMATION|MB_OK "NexView will retry auto-start migration when you next open it."
    ${EndIf}

    ; Write uninstall information
    WriteUninstaller "$INSTDIR\UninstallNexView.exe"
    ; Retain the exact installer as a base for the next differential update.
    ; A missing copy simply causes the updater to download the full package.
    System::Call 'kernel32::CopyFileW(w "$EXEPATH", w "$INSTDIR\update-base.pkg", i 0)i.r0'

    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "DisplayName" "${PRODUCT_NAME}"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "UninstallString" '"$INSTDIR\UninstallNexView.exe"'
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "DisplayVersion" "${PRODUCT_VERSION}"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "InstallLocation" "$INSTDIR"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "Publisher" "${PRODUCT_PUBLISHER}"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "DisplayIcon" "$INSTDIR\NexView.exe"
    WriteRegDWORD HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "NoModify" 1
    WriteRegDWORD HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}" "NoRepair" 1
SectionEnd

Section -AdditionalIcons
    ; Desktop shortcut
    CreateShortCut "$DESKTOP\${PRODUCT_NAME}.lnk" "$INSTDIR\NexView.exe" "" "$INSTDIR\NexView.exe"

    ; Start menu shortcut
    CreateShortCut "$SMPROGRAMS\${PRODUCT_NAME}.lnk" "$INSTDIR\NexView.exe" "" "$INSTDIR\NexView.exe"
SectionEnd

Section "Uninstall"
    ; Check if NexView is running
    StrCpy $1 "NexView.exe"

    nsProcess::_FindProcess "$1"
    Pop $R0
    ${If} $R0 = 0
        MessageBox MB_ICONQUESTION|MB_YESNO "NexView is running. Do you want to close it and uninstall?" IDYES closeApp IDNO cancelUninstall
    ${Else}
        Goto uninstallApp
    ${EndIf}

closeApp:
    nsProcess::_KillProcess "$1"
    Pop $R0
    Sleep 500
    Goto uninstallApp

cancelUninstall:
    SetDetailsPrint both
    MessageBox MB_ICONEXCLAMATION|MB_OK "Uninstallation has been aborted."
    Abort

uninstallApp:
    ClearErrors
    ExecWait '"$INSTDIR\NexView.exe" --autostart-uninstall' $0
    ${If} ${Errors}
    ${OrIf} $0 != 0
        MessageBox MB_ICONEXCLAMATION|MB_OK "Could not remove NexView auto-start. Remove any remaining NexView login tasks in Task Scheduler."
    ${EndIf}
    Call un.UnregisterInstalledService
    SetShellVarContext all
    IfFileExists "$APPDATA\NexViewUnattended" 0 keepMachineProfile
    MessageBox MB_YESNO|MB_ICONQUESTION|MB_DEFBUTTON2 "Delete the machine device ID, saved password and trusted devices? Choose No to keep them for reinstallation." /SD IDNO IDNO keepMachineProfile
    ClearErrors
    ExecWait '"$INSTDIR\NexView.exe" --purge-unattended-profile' $0
    ${If} ${Errors}
    ${OrIf} $0 != 0
        MessageBox MB_ICONSTOP|MB_OK "Could not delete the machine profile. Close all NexView processes and retry the uninstall."
        Abort
    ${EndIf}
keepMachineProfile:
    SetShellVarContext current
    Call un.RemoveUsbmmiddDriver

    ; Delete main executable and uninstaller
    Delete "$INSTDIR\NexView.exe"
    Delete "$INSTDIR\ZSTD-LICENSE"
    Delete "$INSTDIR\update-base.pkg"
    Delete "$INSTDIR\NexViewUpdater.exe"
    Delete "$INSTDIR\NexViewService.exe"
    Delete "$INSTDIR\NexViewSessionHelper.exe"
    Delete "$INSTDIR\NexViewPrivacyCursor.exe"
    Delete "$INSTDIR\NexViewPrivacyWindow.dll"
    Delete "$INSTDIR\UninstallNexView.exe"

    ; Leave the install directory before removing it
    SetOutPath "$TEMP"

    ; Preserve user files even when a custom install path is shared.
    Delete "$INSTDIR\slint_cpp.dll"
    Delete "$INSTDIR\wgc_plugin.dll"
    Delete "$INSTDIR\OPEN-SOURCE-NOTICES.txt"
    Delete "$INSTDIR\usbmmidd_v2\deviceinstaller.exe"
    Delete "$INSTDIR\usbmmidd_v2\deviceinstaller64.exe"
    Delete "$INSTDIR\usbmmidd_v2\idd_instructions.txt"
    Delete "$INSTDIR\usbmmidd_v2\License.txt"
    Delete "$INSTDIR\usbmmidd_v2\usbmmidd.bat"
    Delete "$INSTDIR\usbmmidd_v2\usbmmidd.cat"
    Delete "$INSTDIR\usbmmidd_v2\usbmmIdd.inf"
    Delete "$INSTDIR\usbmmidd_v2\Win32\usbmmIdd.dll"
    Delete "$INSTDIR\usbmmidd_v2\x64\usbmmIdd.dll"
    RMDir "$INSTDIR\usbmmidd_v2\Win32"
    RMDir "$INSTDIR\usbmmidd_v2\x64"
    RMDir "$INSTDIR\usbmmidd_v2"
    RMDir "$INSTDIR"

    ; Delete desktop and start menu shortcuts
    Delete "$DESKTOP\${PRODUCT_NAME}.lnk"
    Delete "$SMPROGRAMS\${PRODUCT_NAME}.lnk"

    ; Delete registry uninstall entry
    DeleteRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${UNINSTALL_REG_KEY}"

    ; Preserve shared NexView user profiles and credentials.
SectionEnd

; ------ Functions ------
Function LaunchApp
    ${If} $UpdateMode = 1
        Return
    ${EndIf}
    Exec "$INSTDIR\NexView.exe"
FunctionEnd

Function .onInstFailed
    SetErrorLevel 1
FunctionEnd

Function StopInstalledService
    IfFileExists "$INSTDIR\NexView.exe" 0 stop_with_sc
    IfFileExists "$INSTDIR\NexViewService.exe" 0 stop_with_sc

    DetailPrint "Stopping existing NexView service"
    ExecWait '"$INSTDIR\NexView.exe" --service-stop' $0
    ${If} $0 = 0
        Return
    ${EndIf}

stop_with_sc:
    DetailPrint "Stopping existing NexView service via Service Control Manager"
    ExecWait '"$SYSDIR\sc.exe" stop ${PRODUCT_SERVICE_NAME}' $0
    ${If} $0 != 0
    ${AndIf} $0 != 1060
    ${AndIf} $0 != 1062
        MessageBox MB_ICONSTOP|MB_OK "Failed to stop the existing NexView service. The installation will be aborted."
        Abort
    ${EndIf}
    Sleep 1500
FunctionEnd

Function RegisterInstalledService
    IfFileExists "$INSTDIR\NexView.exe" 0 missing_service_binary
    IfFileExists "$INSTDIR\NexViewService.exe" 0 missing_service_binary
    IfFileExists "$INSTDIR\NexViewSessionHelper.exe" 0 missing_service_binary

    DetailPrint "Registering NexView service"
    ExecWait '"$INSTDIR\NexView.exe" --service-install' $0
    ${If} $0 != 0
        MessageBox MB_ICONSTOP|MB_OK "Failed to register the NexView service. The installation will be aborted."
        Abort
    ${EndIf}

    ; Preserve an existing unattended opt-in and resume it after upgrades.
    ; A fresh install still registers the ordinary on-demand lock-screen service.
    SetRegView 64
    ReadRegDWORD $1 HKLM "Software\NexView\Unattended" "Enabled"
    SetRegView 32
    ${If} $1 = 1
        ExecWait '"$INSTDIR\NexView.exe" --service-start' $0
        ${If} $0 != 0
            MessageBox MB_ICONEXCLAMATION|MB_OK "Could not restart the unattended host. Run NexView.exe --service-start from an administrator terminal."
        ${Else}
            DetailPrint "Checking NexView service, host version and signaling"
            ExecWait '"$INSTDIR\NexView.exe" --service-check' $0
            ${If} $0 = 0
                DetailPrint "NexView unattended host online"
            ${ElseIf} $0 = 4
                MessageBox MB_ICONEXCLAMATION|MB_OK "NexView 已安装，后台主机已启动，信令尚未上线。请检查网络和服务器设置。" /SD IDOK
            ${Else}
                MessageBox MB_ICONEXCLAMATION|MB_OK "NexView 已安装，无人值守自检失败（$0）。请以管理员身份运行 NexView.exe --service-repair 后重试。" /SD IDOK
            ${EndIf}
        ${EndIf}
    ${EndIf}
    DetailPrint "NexView service registered"

    Return

missing_service_binary:
    MessageBox MB_ICONSTOP|MB_OK "NexView service files are missing from the installer package. The installation will be aborted."
    Abort
FunctionEnd

Function un.UnregisterInstalledService
    ; Also disarm unattended startup when removal must fall back to sc.exe.
    SetRegView 64
    DeleteRegKey HKLM "Software\NexView\Unattended"
    SetRegView 32
    IfFileExists "$INSTDIR\NexView.exe" 0 unregister_with_sc

    DetailPrint "Stopping NexView service"
    ExecWait '"$INSTDIR\NexView.exe" --service-stop' $0
    ${If} $0 = 0
        DetailPrint "Removing NexView service"
        ExecWait '"$INSTDIR\NexView.exe" --service-uninstall' $0
        ${If} $0 = 0
            Return
        ${EndIf}
    ${EndIf}

unregister_with_sc:
    DetailPrint "Removing NexView service via Service Control Manager"
    ExecWait '"$SYSDIR\sc.exe" stop ${PRODUCT_SERVICE_NAME}' $0
    ${If} $0 != 0
    ${AndIf} $0 != 1060
    ${AndIf} $0 != 1062
        MessageBox MB_ICONSTOP|MB_OK "Failed to stop the NexView service. Uninstall will be aborted."
        Abort
    ${EndIf}
    Sleep 1500

    ExecWait '"$SYSDIR\sc.exe" delete ${PRODUCT_SERVICE_NAME}' $0
    ${If} $0 != 0
    ${AndIf} $0 != 1060
        MessageBox MB_ICONSTOP|MB_OK "Failed to remove the NexView service. Uninstall will be aborted."
        Abort
    ${EndIf}
FunctionEnd

; The session helper (or an elevated NexView) installs the bundled usbmmidd
; driver on first headless use and records HKLM\SOFTWARE\NexView\
; UsbmmiddDriverInstalled in the 64-bit registry view. Only a driver NexView
; installed is removed here; one set up by the user for other software stays.
; deviceinstaller64.exe resolves usbmmIdd.dll relative to the working
; directory, so run it from the driver folder. Failures are logged, not fatal:
; the driver can still be removed from Device Manager.
Function un.RemoveUsbmmiddDriver
    IfFileExists "$INSTDIR\usbmmidd_v2\deviceinstaller64.exe" 0 done

    SetRegView 64
    ClearErrors
    ReadRegDWORD $0 HKLM "Software\${APP_NAME}" "UsbmmiddDriverInstalled"
    ${If} ${Errors}
    ${OrIf} $0 != 1
        SetRegView lastused
        Return
    ${EndIf}

    DetailPrint "Removing the usbmmidd virtual display driver installed by NexView"
    SetOutPath "$INSTDIR\usbmmidd_v2"
    ; Unplug every virtual monitor first (the driver allows up to four).
    StrCpy $1 0
unplug_loop:
    nsExec::ExecToLog '"$INSTDIR\usbmmidd_v2\deviceinstaller64.exe" enableidd 0'
    Pop $2
    IntOp $1 $1 + 1
    ${If} $2 = 0
    ${AndIf} $1 < 4
        Goto unplug_loop
    ${EndIf}
    nsExec::ExecToLog '"$INSTDIR\usbmmidd_v2\deviceinstaller64.exe" stop usbmmidd'
    Pop $2
    nsExec::ExecToLog '"$INSTDIR\usbmmidd_v2\deviceinstaller64.exe" remove usbmmidd'
    Pop $2
    ${If} $2 != 0
        DetailPrint "usbmmidd driver removal returned $2; remove 'USB Mobile Monitor Virtual Display' from Device Manager if it remains"
    ${EndIf}
    SetOutPath "$TEMP"

    DeleteRegValue HKLM "Software\${APP_NAME}" "UsbmmiddDriverInstalled"
    DeleteRegKey /ifempty HKLM "Software\${APP_NAME}"
    SetRegView lastused

done:
FunctionEnd
