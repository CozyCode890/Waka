; Waka installer (Inno Setup 7). Build with installer\build-installer.ps1, which first runs
; `mvnw -Ppackage clean package` to produce dist\target\app-image\Waka.
;
; Per-user install, no admin prompt: files go to %LOCALAPPDATA%\Programs\Waka.
; User data is never touched: %APPDATA%\Waka (settings, keymap, run history) and
; %USERPROFILE%\wekafiles (Weka packages) live outside {app} and survive uninstall.

#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif

[Setup]
; Fixed forever: upgrades find the previous install through this id.
AppId={{EE63B0B0-88C6-4CFF-8629-DEAF7FC1EA52}
AppName=Waka
AppVersion={#AppVersion}
AppVerName=Waka {#AppVersion}
AppPublisher=CozyCode890
AppPublisherURL=https://github.com/CozyCode890/Waka
AppSupportURL=https://github.com/CozyCode890/Waka/issues
AppUpdatesURL=https://github.com/CozyCode890/Waka/releases
PrivilegesRequired=lowest
DefaultDirName={autopf}\Waka
DisableProgramGroupPage=yes
DisableDirPage=auto
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
; Follows the Windows light/dark setting, like the app's Auto theme.
WizardStyle=modern dynamic
Compression=lzma2/max
SolidCompression=yes
OutputDir=Output
OutputBaseFilename=Waka-Setup-{#AppVersion}
UninstallDisplayIcon={app}\Waka.exe
UninstallDisplayName=Waka

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Files]
; jpackage marks Waka.exe read-only, hence overwritereadonly / uninsremovereadonly.
Source: "..\dist\target\app-image\Waka\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs overwritereadonly uninsremovereadonly
Source: "..\assets\audio\README.md"; DestDir: "{app}\assets\audio"; Flags: ignoreversion
Source: "..\LICENSE"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\Waka"; Filename: "{app}\Waka.exe"
Name: "{autodesktop}\Waka"; Filename: "{app}\Waka.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\Waka.exe"; Description: "{cm:LaunchProgram,Waka}"; Flags: nowait postinstall skipifsilent

; No [UninstallDelete] on purpose: anything outside {app} belongs to the user.
