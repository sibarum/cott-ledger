# Checking the answers with Z3

The method behind the calculator is tested and not proved. So there is a second opinion: `AuditTest` types sessions into the calculator and has
[Z3](https://github.com/Z3Prover/z3), a solver by other people, look for numbers that go against each answer. The calculator itself does not need Z3.

```sh
mvn test -Dtest=AuditTest -Dz3=/path/to/z3
mvn test -Dtest=AuditTest#randomSessions -Dz3=/path/to/z3 -Daudit.random=100 -Daudit.seed=1
```

Without `-Dz3` the test is skipped. Version 5.5.0 was used. The first line takes a bit more than a minute. What did not hold is written to
`cott-ledger/target/audit.txt`.

## How it works

An answer holds if the lines before it and the opposite of the answer cannot be so together. Every unknown can be any complex number, so it is written as two real
ones (`Smt`). That is done from the entries as typed, and not from what `Ordinary` or `Above` make of them, so that the audit does not share their mistakes. It does share
the reading of a line (`Typed`), and the powers of fractions that `Turns` works out while a line is read.

`a/b` is some `q` with `q b = a`. So nothing fits `1/0`, and `0/0` can be anything.

### Areas

No numbers fit the lines that say what an area is, such as `D x - x D = 1`. So they are read as `Areas` reads them: `D` is the slope, `J` the area from where it starts,
and `u J r v` the area under `r` (`Measured`). That reading is taken as given and not checked. How large the area is, is (`Strips`):

1. The range is cut into strips. In each a polynomial `p` is guessed that runs close to `r`.
2. Z3 shows that everywhere in the strip `r` has a value, and is no further from `p` than some small number.
3. The area under `p` is an exact fraction. So the area under `r` is between two fractions, and that is all that Z3 is told of it.

No code is shared with `Areas` for this. A bad guess is refused and gives no bounds. `pi` is four times an area, and comes out to about 40 digits.

`WRONG` is only said of an answer that does not hold anywhere between the bounds. If a line was rejected, it is `WRONG` if the line fits with the area at either end, and only
where there is one area. Everything else that is not shown to hold is `LOOSE`.

### Verdicts

| verdict | meaning |
|---|---|
| `HOLDS` | no numbers go against the answer |
| `WRONG` | some do |
| `MISSED` | no numbers fit the lines, and the calculator did not say so |
| `ZERO_OVER_ZERO` | some go against it, but only where there is a `0/0` |
| `COULD_SETTLE` | the calculator said "not settled", and Z3 can tell |
| `UNKNOWN` | Z3 did not find out in time |
| `LOOSE` | something in it cannot be written for Z3, such as `2^x`, or is an area known by its bounds only, and the rest does not show that it holds |
| `EMPTY` | what is asked about has no value, so nothing can go against the answer |
| `SKIPPED` | it is not checked |

`WRONG` and `MISSED` fail the test. The test also turns right answers round, to see that wrong ones are found.

## What is not checked

* Anything after the calculator says that no ordinary value fits, but for areas. Only that nothing fits is checked, and not the quaternions or slopes that follow.
* `:nolaws`, scopes, and whether something is a fraction.
* Powers with an unknown exponent, or with an area in it, such as `2^pi`.
* What `D`, `J` and the rest come to by themselves, such as `D^2 J x v`. Only what is read off with a `u` is a number.
* An area under anything but one polynomial over another, with two `J` in it, or whose function is not given outright by lines like those of `$Pi()`. An area that is given a
  size though the function has no bounds there is not noticed either.
* The reasons that are given when a line is rejected.

## The sessions

`cott-ledger/src/test/resources/sessions.txt` has what the other tests type, with an empty line between sessions. It was recorded once, by running them with a copy of
`Calculator` that wrote down every line. A new test is not in it until it is recorded again or its lines are added by hand.
