@echo off
rem The calculator. Needs `mvn compile` first.
java -cp "%~dp0cott-ledger\target\classes" sibarum.cott.ledger.Calculator %*
