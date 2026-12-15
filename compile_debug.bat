@echo off
set JAVA_HOME=C:\Users\user\.jdks\microsoft-jdk17\jdk-17.0.21.1+2
cd C:\Users\user\Dilla-Food-Delivery-Mobile-App
call gradlew.bat :app:compileDebugKotlin %*
