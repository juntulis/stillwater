@echo off
rem A second Zen for trying out sync. It keeps everything in .zen-test (not in git) and shares only
rem the program itself with the everyday Zen: no tabs, no settings, no account.
rem Sign in here with the TEST Mozilla account only.
setlocal
for %%I in ("%~dp0..\.zen-test") do set "PROFILE=%%~fI"
if not exist "%PROFILE%" mkdir "%PROFILE%"
copy /y "%~dp0zen-test.user.js" "%PROFILE%\user.js" >nul || exit /b 1
start "" "%ProgramFiles%\Zen Browser\zen.exe" -no-remote -profile "%PROFILE%" %*
