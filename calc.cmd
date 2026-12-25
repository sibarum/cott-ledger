@echo off
rem The calculator. Needs `mvn compile` first.
java -cp "%~dp0target\classes" sibarum.cott.ledger.Calculator %*
