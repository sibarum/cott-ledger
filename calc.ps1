# The calculator. Needs `mvn compile` first. In cmd use calc.cmd, where ^ needs quotes round it.
if ($args.Count -eq 0) { java -cp "$PSScriptRoot/cott-ledger/target/classes" sibarum.cott.ledger.Calculator }
else { java -cp "$PSScriptRoot/cott-ledger/target/classes" sibarum.cott.ledger.Calculator @args }
