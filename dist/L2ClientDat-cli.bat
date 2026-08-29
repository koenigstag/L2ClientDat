@echo off
@title L2ClientDat CLI - L2jMobius Edition
@"%JAVA_HOME%\bin\java.exe" -Dfile.encoding=UTF-8 -Djava.util.logging.manager=org.l2jmobius.log.AppLogManager -Xms256m -Xmx2g -cp .\libs\L2ClientDat.jar org.l2jmobius.cli.L2ClientDatCli %*
