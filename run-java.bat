@echo off
cd /d %~dp0
if not exist java-core\out mkdir java-core\out
dir /s /b java-core\src\*.java > %TEMP%\campusmuleguard-sources.txt
javac -d java-core\out @%TEMP%\campusmuleguard-sources.txt || exit /b 1
java -cp java-core\out com.campusmuleguard.RiskEngineTest || exit /b 1
java -cp java-core\out com.campusmuleguard.Main
