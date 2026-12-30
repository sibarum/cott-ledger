# COTT ledger: reference

What every part of the ledger does, what the tests show, and where the limits are. For an introduction, see the [README](../README.md).

A ledger of mathematical expressions, kept exactly as written, with exact readings on top. It is a first version, made to
test some of the [hypotheses](https://github.com/sibarum/cott-lean/blob/develop/Distinctions/docs/hypotheses.md) in `cott-lean`: H1, H2, H4, H5, H7 and H8.

## The idea

**The ledger** (`Ledger`, `Entry`) only grows. An entry says how a value is asked for, never what it is:

| entry | known | asked for |
|---|---|---|
| whole number | | |
| closed | both sides | `a + b` or `a * b` |
| completed | a closing and one side | the other side: subtraction and division |
| opened | both closings | the two sides of a pair |
| acting | a number and a value | that many of the value joined: `number * value` by `+`, `value ^ number` by `*` |
| unknown | its own definition, which may mention it | whatever fits |

It simplifies nothing, and writing an entry does not claim that anything fits it. `x - x`, `1/0` and `x = x + 1` are
all good entries.

**A reading** says what entries come to:

* `NewPairs`: every opened pair is new. No side is told from its partner.
* `Reals`: every side is a real number. The two sides are fixed but not which is which, so an answer is the set of
  possibilities *not ruled out yet*. Every entry it rests on has to be real, what cancels included. `settle` makes a measurement, and what rests on the same pairs then agrees with it.
* `Counts`: an entry is so many of each of several bases. A question about values that join becomes a question about the
  numbers acting on the bases, one level down. The same code does `3 * x + 4 * x` and `2^3 * 2^4`: each is `3 + 4` of its base, written as
  an entry. So dividing by a base and taking a logarithm to it are one question.

  The bases come from the question. By `*` they are whole numbers that share no factor with each other, found by taking
  out common divisors, so nothing has to be factored into primes. If the numbers differ on such bases, the values differ,
  and bounds on logarithms then give the order.

* `Slopes`: moves one entry and says what the others do. If `x` becomes `x + s`, what mentions it becomes a series in `s`, worked
  out exactly up to any power, with no limits and nothing small. `slopes(y, x, at, order)` gives the value, the slope, the
  slope of the slope and so on. They are written as entries, so `Reals` and the rest can be asked about them.

  The side of a pair, or an entry that mentions itself, moves so that it goes on fitting. So the slope of a root is found
  without working out the root.

  Where a division comes to `0/0` at the place, the zeros that both parts start with are left out, and one series fits what is left. So
  `(x * x - 4)/(x - 2)` at `2` has the value `4` and the slope `1`. The entry put there is still `0/0`: the `4` belongs to the moving.

* `Loops`: reads **links** and nothing else. `link(from, to, step)` says that turning by `step` from the direction of one node
  gives the direction of the next. The nodes may be unknowns with no value. Going round a loop, the links either contradict
  each other, or agree and undo themselves, or agree and leave a whole number of full turns, which is a twist.

  A direction is an unreduced pair, turning is multiplication, and full turns are counted by the signs of the pair as it
  passes the start. There are no angles, and `NoAnglesTest` keeps it so. Which side of the pair is the unit is chosen by
  whoever reads; the other side gives the opposite count.

* `Around`: counts the zeros and poles of a fraction in `x` inside a loop, by how often it turns as `x` goes round. The loop is
  straight from corner to corner, and `count(y, x, corners)` is exact however few there are. Each side is cut only until the
  curve on every piece lies to one side of zero. Whether a zero is on the loop itself is decided exactly, and then nothing fits.

  `zeros(y, x, within)` finds every zero, each in a box of its own as small as asked for, by cutting a box and counting in each
  part. It says how often each is repeated, and none can be missing, since the counts have to add up.

* `CoupledLoops`: reads links by two pairs at once, where the order of steps matters. `couple(a, b, sum)` says how the pairs
  stand to each other: `a * b` is itself a side of a pair with that sum. A step and its negative are one orientation, so a
  loop that comes back is either undone or twisted, and there is no further count.

  A step is one entry. Links that share it go the same way, even where the way is not decided.

* `Together`: asks whether steps can all have values at once, with coupled systems side by side. A value for a step is one
  side of the step's own pair, as a number. Each loop holds only steps that commute. When loops cannot be met together it
  names the ones that clash, none of which can be left out.

* `Debts`: not a reading of entries, but a small model beside them. Nodes are owed something or have some to spare, and it moves along
  links, which may flip its sign or multiply it. A flow is taken apart into what *settles* (it runs downhill between heights) and what *circles* (it leaves every
  node as it was). A flow is also the record of the move, so running it back undoes it.
  It cannot hold how often something went round, so a parcel keeps that count.

* `DebtGraph`: a graph of `+` and `*` that finds its own links. Every place has a value, guessed or held, and a closing that does
  not hold has a debt. The places are the links, and a round passes the debts along them once. Where both sides of a `*`
  change, one change times the other lands too: the corner.

* `Residues`: remembers what cancelled. An entry comes to a `Memory`, its value and beside it whatever `+` erased on the way, by how many
  zeros it is on. So `3 - 3` is `0` with `3` on one zero, `5 - 5` is `0` with `5` on one, and they are not the same. A `0` that came from
  cancelling can be divided by, and multiplying by it again gives back what was there. `Memory.undo` gives every left side a closing may have had, from the
  result and its right side.

  `t - s` is read as `t + (-s)`, so that the cancelling is carried out. Read as "what and `x` make `x`", `x - x` would be a bare `0` and
  keep nothing. A `0` as typed is one zero, `0^1`, as `1` is `0^0`: it is what `1 - 1` comes to. The values are the ordinary ones, which is proved in `LedgerMemory.lean` in `cott-lean`.

  Ones are counted as well, since `1` is `0^0` and `1 * 1` is `0^(2 * 0)`. Every number as typed but `0` has one `1`, a product has those of its factors,
  and different counts stay apart in a sum. `1^m - 1^n` is `0^(m/n)`. Dividing takes ones out and leaves the last, so `1/1` is `1`. What it did not
  find is owed: `1/1^2` is `1`, owes a one, and times `1^2` it is `1` again. Each entry is finished before anything uses it, and what owes stands as
  one `1` there, so `1/1^2 - 1` is `0`. Zeros keep the ones multiplied into them: `5 * 0` has the one of the `5`, and `5 - 5` has none. They have the same
  amounts and are not the same.

* `Readings`: every value in one way or two. The first is exact, the simplest expression in whole numbers. The second says about what
  decimal it is, and is left out if the first is a plain whole number.

  | written | exact | about |
  |---|---|---|
  | `2 + 3` | `5` | |
  | `3/6` | `1/2` | `0.5` |
  | `2 * 3` | `6` | |
  | `3 - 3 + 5` | `5 + (3 - 3)` | `5` |
  | `1/(1 + 0)` | `1/(1 + 0)` | `1` |
  | `1/0` | `1/0` | no number |
  | `8^(1/2)` | `2*2^(1/2)` | `2.82842712474...` |
  | `x` with `x = 1 + 1/x` | `(1 + 5^(1/2))/2` or `(1 - 5^(1/2))/2` | `1.61803398874...` or `-0.618033988749...` |

  The exact one keeps the zeros that `Residues` does, and says so as an expression. How many ones were counted is not shown. Written to a ledger again, it is read the same. A quotient
  that never ends is left as it is, and times what is under it, it is what is over it. Added to something, it stays beside it, so
  `1/(1 + 0) - 1/(1 + 0)` is kept as written.

  Ones are not counted where there are roots, or unknowns that lines or loops say something of. Zeros are kept there by keeping what was written.
  If no square root says what an unknown is, it is given as a zero of its polynomial, `root of x^5 - x - 1`, even where some other expression would do.
  An answer that divided by an unknown does not say that it may not be 0; `Ordinary` does.

* `NoLaws`: assumes no law at all: not grouping, not order, not that `*` goes through `+`, and not that `0` or `1` leaves anything as it
  was. Whole numbers are added and multiplied by their tables, and every other closing is a value of its own. Two entries are the same only
  if the lines make them so. A completion is the one value already there that completes it, and if there is none it is a new value with
  that one line. So `1/0` completes, to a value `ω` with `ω * 0 = 1`.

  The old proof that this makes `1 = 2` went `1 = ω * 0 = ω * (2 * 0) = (ω * 2) * 0`, and the last step is grouping. Here `ω * (2 * 0)`
  is `1` and `2 * (ω * 0)` is `2`, while `(ω * 2) * 0` is neither. The rings that the other readings use have every law, and their
  "nothing fits" for `1/0` comes from those laws.

* `Ordinary`: laws belong to values. A value is ordinary until something shows that it is not, and the laws are used only where everything
  they touch is ordinary. An unknown needs no definition: it is carried along by name, and `equate(a, b)` says that any two entries are
  the same, and `differ(a, b)` that they are not. So after `x = 2 - y`, `x^2 + 2 * x * y + y^2` is `4`, though neither has a value.

  Not ordinary are what completes a side of zero, an unknown that no ordinary value fits, and what is made from those, unless the lines bring
  it back: `1/0` is not, and `1/0 * 0` is `1`. An answer that divided by something that may be zero says so: `x/x` is `1` if `x` is not `0`.
  Where the answer still shows what it divides by, as `1/(x + 1)` does, nothing more is said of that.
  If a later line makes it `0`, the answer is worked out again without that law.

  Where no ordinary value fits, less is given up first: only that order does not matter, and that a product is zero only if one of its sides is.
  So after `i^2 = -1`, `j^2 = -1`, `i * j = k` and `j * i = -k`, which no numbers fit, `j * k` is `i` and `1/(1 + i)` is
  `1/2 - 1/2 * i`. Ordinary values go past these as before, so `x * i` is `i * x`. An answer is multiplied out only if something that was said
  can be used on it, and otherwise stays as written if that is shorter. Only if that does not fit either, as for `x = x + 1`, is nothing
  left but the lines. What the lines make is then worked out as rules for words (`Words`, `Rules`).

  `differ` can rule out the last number that would fit. `e^2 = 0` makes `e` zero, but if `e` is also said to differ from `0`, no number is left, and
  `e` is a dual number: `(x + e)^3` is `x^3 + 3 * x^2 * e`. What differs from `0` can be divided by with no condition.

  What the lines make together is a Gröbner basis (`Basis`). An ordinary value is a number, real or not. The lines are said to disagree
  only if they make two numbers one, or two things that were said to differ, with no law but the tables of numbers. Roots and powers of numbers count as
  numbers there, so `2^(1/2) = 3` is rejected. That is not seen for a part of a power of a number off the line, as in `(1 + (-1)^(1/2))^(1/2)`.

`Ordinary`, `NoLaws` and `Readings` are the only readings that read `equate` and `differ`. `Above` compares what `bound(a, b, strict)` said is below what, and what `face(a, b, is)` said faces the same way, and goes by
what `Ordinary` makes of the rest. `rest(a, b)` writes a new unknown for what is left of `a`, and says so. Only these two read that.

In the first two, one rule does all the work: a side of a pair with sum `s` and product `p` has
`a * a = s * a - p`. No unit has a name, in the code or in the ledger.

```java
Ledger l = new Ledger();
int x = l.unknown();
l.define(x, l.divide(l.whole(-1), x));                            // x = -1/x

new Reals(l).compare(x, l.whole(0)).nothingFits();                // true
new NewPairs(l).same(l.multiply(x, x), l.whole(-1));              // settled: true
```

An entry that mentions itself is kept by the same kind of rule, whatever its degree: `x = x^5 - 1` has `x^5 = x + 1`, and nothing
is solved. Two entries are the same if what is left of them after that is the same.

Unknowns can be defined through each other, as `x = y + 1` with `y = x * x`. If one of them is on every loop, it is kept like that and the
others are what their definitions come to. If none is, as in `x = x * x - y` with `y = y * y - x`, a Gröbner basis says what the definitions
make together (`Mutual`). If it holds a number they clash, and if it says every unknown is a polynomial in one of them, that one is kept and
the rest follow from it. `Mutual.lean` in `cott-lean` says when they can be kept and that this is all they say.

## The calculator

`mvn compile`, then `./calc`, or `.\calc` in PowerShell. Names become unknowns, operations become entries.
Numbers are read by `Readings`, exactly and then as a decimal, and the rest by `Ordinary`.

```
> (x+y)^2
(x + y)^2
> x = 2 - y
> (x+y)^2
4
> x^2 + 2 x y + y^2
4
> x + y =? 2
same
> x
2 - y
> w = 1/0
no ordinary value fits w, so the laws are not used there
> w*0
1
> 3/6
1/2  ~  0.5
> 5 - 5
5 - 5  ~  0
> 1 + 2*3
7
```

* What comes to a number is read exactly, with the zeros that are left, and then about what decimal it is, unless it is a plain
  whole number. What is said by names is given in terms of them, and so is anything whose order may matter. Questions with `=?` are about
  the ordinary values, so `5 - 5 =? 0` is `same`, and `0/0 =? 1` is not settled though `0/0` reads as `1`.

* A line with `=` says that things are the same. It never puts a new value in place of an old one, so `x = 5` and then `x = 6` do not fit,
  and the second is not taken. Whenever that happens the answer starts with `Rejected! Reason:`, and nothing on that line was said.
  The reason is the first thing on the line that is not so by what was said before, if there is one, as in `pi is not 3`. A line without `=` asks what something comes to.
  If a line leaves only `0` for a name, and that was not typed as such, you are told so, as everything made from it is then `0` too: after `e^2 = 0`,
  `e` is `0`. If that is not what you mean, `e != 0` says so. It is rejected if the name has to be `0` anyway.
* `=?` asks whether two things are the same, as `i h =? h i`. With commas it is asked whether all of it is so. One line cannot both ask and say.
* A name whose order may matter is given in terms of the names written before it, if the lines settle that: after `$H()`, `k` is `i j`, and `i` is just
  `i`. This is looked for only when the name alone is asked for, or compared with `=?`, and it stops after so much work. Then the name is all it says.
* `!=` says that two things differ: after `x != 0`, `x/x` is `1` with no condition. `x !=? 2` asks, and the answer is `yes` or `no`. It stands
  between two things only.
* `<`, `<=`, `>` and `>=` say what is below or above what, and `<?`, `<=?`, `>?` and `>=?` ask. They and `=` can stand in a row, as in
  `0 < x <= y = z`, if all of them face one way. `a <= b` says that both are real numbers, or made of real numbers side by side as below, and that `b - a` is not below zero, so `x <= x` says no more
  than that `x` is real, and `i > 0` does not fit with `i^2 = -1`. If you ask, you are told that there is no order, and why. `<` also says that they differ. An unknown need not be real, so `x^2 >=? 0` is
  `yes, if x is a real number`. Numbers that do not fit are no longer shown: after `x^2 = 4, x > 0`, `x` is `2`.

  A question is answered by taking the opposite and looking for a sum that comes to a number below zero (`Above`). It is made of what was said, products of two of
  those (of three if there are few), squares, the numbers that fit an unknown, and what is known of powers and whole numbers. The sum is found exactly. What needs higher products is "not settled".
  What is compared need not be made of ordinary values. After `$Calculus()` and `u x = u, u v = 1`, `u J r v` is a number, and `0 <= u J f^2 v` says
  that the area under `f^2` from `0` to `1` is not below zero. That has to be said of each `f`. That is a way to say something of an
  `f` that is not known. One that is known is measured.
* `a & b` says that `a` and `b` face the same general direction, less than a quarter turn apart, and `a !& b` says that they do not. `&?` and `!&?` ask. Read it as
  "`a` together with `b`": for real numbers it says that they have the same sign, so `-2 & -3` holds. `0` faces no way, so it is `!&` everything, itself too, and `a & b` says
  that neither is `0`. Each stands between two things only, as `a & b, b & c` says `a & c` only if `a` and `c` are real. `&&` and `||` mean nothing yet.

  With `a'` for the mirror image of `a`, which has `-i` for `i`, `a & b` is `a b' + b a' > 0`. That is a real number for any `a` and `b`, so it is one more
  thing that is above zero for `Above`. It does not change if `i` and `-i` trade places, or if both sides are multiplied by the same number other than `0`. A real number is its own mirror image. For
  one that is not, it is found from its square, from a power of it that is `1` or `-1`, or from a line that says that something with it is real: after
  `x + i <= 5`, `x &? -i` is `yes`. For quaternions the mirror image of a product is that of its sides the other way round.
* If `h^2 = 1` though `h` is neither `1` nor `-1`, whatever is made of `h` is two real numbers side by side: what it is with `1` for `h`, and with `-1`. `a < b`, `a <= b` and `a & b` say
  it of both. So `2h < 5`, but neither of `0` and `h` is above the other, and `0 < 1 + h` is not so, though `0 <= 1 + h` is. If `eps^2 = 0`, only what is left without `eps` is compared:
  `0 < 1 + eps`, and neither of `0` and `eps` is above the other. There are no turns here, so `&` says that each part has the same sign.

  For `h` this is the usual order of pairs, but for one thing: `<` is often taken to mean `<=` and not the same, and then `0 < 1 + h`. Here `a < b` is `b - a & 1`, as it is for real numbers.
  With `t + x h` as a time and a place, `a < b` says that something slower than light gets from `a` to `b`, and `a <= b` that light may too. `eps` is often taken to be above zero and below every
  fraction above zero. That is not assumed here, since `-eps` would do as well.
* An area is measured (`Areas`). To the ledger `D` and `J` are only things with some lines about them. If those lines are the ones of `$Calculus()`, then `D` is read as the slope by a
  real number `x`, `J` as the area from where it starts, and a `u` with `u x = a u, u v = 1` as reading off at `a`. So `u J r v` is the area under `r` from there to `a`. That reading is
  not among the lines, and it is all that is known here of what an area is. `r` has to be one polynomial in `x` over another, by a line such as `r (1 + x^2) = 1`, and to commute with `x`.
  It is cut into strips and in each written as a series with bounds on what is left out, so what is said of it is certain. Where `r` has no bounds it has no area.

  An unknown that is so many areas is an ordinary number: it commutes with everything, has a decimal, can be compared, and cannot be said to be a number that it is not. After
  `r (1 + x) = 1, (1 + x) r = 1, r x = x r`, `u J r v` is the logarithm of `2`. Two areas with the same decimal are not taken to be the same. Without the laws nothing is measured.
  An unknown in an equation with an area is ordinary too, and has a decimal if everything else in the equation has a size and it stands there in one power only: after
  `$Pi()` and `y pi = 2`, `y` is about `0.636619772367...`. If that power is not `1` it also has to be known on which side of zero it is, as in `b^2 = pi, b > 0`.
* A space multiplies, exactly as `*` does: `2 x y` is `2*x*y`, `xy` is one name, and `1/2 x` is `(1/2)*x`. So does nothing at all in `2x` and
  `2(y + 1)` or `(x + 1)(y + 1)`. But a name with a bracket right after it calls a function, whether there is one or not: `x (y + 1)` and `x*(y + 1)`
  multiply, and `x(y + 1)` never does.
* `-x^2` is `-(x^2)`, `a^b^c` is `a^(b^c)`, and `0.1` is exactly `1/10`.
* A power of `-1` is so many half turns: `(-1)^(1/2)` is a quarter turn, and `(-1)^2` a whole one. A negative number is half a turn round, and any other has not turned.
  `*` adds turns, `/` takes them away and powers multiply them (`Turns`). Whole turns change no value and are not shown: `(-1)^(5/2)` is `(-1)^(1/2)`.

  No power of `1` turns: `1^x` is `1` for every `x`. `0^x` is `0` if `x` is known to be above zero, so also after `x >= 1`. How many ones or zeros were
  multiplied is not shown. Only the reading `Residues` keeps count of that.

  A number is only where it ends up. Its power starts from the shortest way round to it from `1`, and if two are as short, from the one over the upper side: with
  `y = r (-1)^h` and `h` above `-1` and up to `1`, `y^n` is `r^n (-1)^(h n)`. So `((-3)^2)^(1/2)` is `3`, as `9^(1/2)` is, and `((-1)^3)^(1/2)` is `(-1)^(1/2)`, though
  `(-1)^(3/2)` is the opposite of that. `x^2 = 9` allows both roots. `i^2 = -1` does not say which way `i` turns, and `i = (-1)^(1/2)` does.
  So `y^n` with `n` from `-1/2` to `1/2` never points to the left, whatever `y` is: `y^(1/2) < 0` and `y^(1/2) & -1` are rejected. It can still be `0` or straight up.
  Any `n` between `-1` and `1` limits the turn like that, also in an equation: no ordinary `y` fits `y^(1/2) = -1 - 2 (-1)^(1/2)` or `y^(1/3) = -2`.

  A number made of roots and powers of `-1` is somewhere (`Places`), and that tells it from others that fit the same polynomial: `(-1)^(1/4) + (-1)^(-1/4)` is
  `2^(1/2)`. `(-1)^(1/n)` is the zero of `z^n + 1` furthest to the right and not below. For `n` above 24 it is found by
  the binary digits of `1/n`, each of which is half of the turn before it.

  This goes on through roots and lines. After `d^2 = 17 - 4 ((-1)^(1/4) + (-1)^(-1/4)), d > 0`, `d` is about `3.368`, though `4.760` fits `d^4 = 34 d^2 - 257` as well. That
  is how far apart two things are that are `1` and `4` away and a quarter of a half turn apart. Without `d > 0` its opposite is left too. If no such polynomial is found there is still a decimal, but only for what is
  its own mirror image, and so certainly real: `(-1)^(1/100) + (-1)^(-1/100)` has one.

  Powers of `-1` that are the same are a whole number of turns apart. So after `(-1)^h = (-1)^(1/3)`, `(h - 1/3)/2` is whole, and with `0 <= h < 2`, `h` is `1/3`.
  If the lines say where `(-1)^h` is, and it is no such part of a turn, `h` has a decimal once only one is left between what it is said to be above and below. It is found by squaring, which doubles a turn.
* An exponent can be anything (`Powers`). A power is known by how often it takes each thing its base is made of, so `6^x` takes `x` twos and `x` threes. If some
  powers, each taken a whole number of times, come to a whole number of those things, then their product is that product. This gives `a^b a^c = a^(b + c)`,
  `a^(-b) = 1/a^b`, `(a^b)^3 = a^(3 b)` and `2^x 3^x = 6^x`. No power of what is not zero is zero. `(a^b)^c = a^(b c)` and `(a c)^b = a^b c^b` are not
  always so, and do not follow.

  `((-3)^2)^x` is `9^x`, and need not be `(-3)^(2x)`.

  Where order matters in the exponent, as in `2^i`, exponents are added only if they go past each other, and the power goes past whatever its exponent goes past.
  If it matters in the base, only whole powers are worked out.

  A real power of what is above zero is above zero. Of two powers of one base above 1, the one with the greater exponent is greater. If base and exponent have a
  size, so has the power: `2^pi` is about `8.82497782707...`. The other way round, `x` is `3` after `2^x = 8` if it is real. Others that fit also turn, and are
  not listed.
* `a % b` is what is left of `a` after taking away `b` a whole number of times. It is at least `0` and less than `b`, so `-1 % 3` is `2`. Writing it says that `a` is
  a real number and `b` one above zero. How many times it was taken away is `(a - a % b)/b`. `%` binds as `*` and `/` do: `x + 7 % 2` is `x + (7 % 2)`.

  `a % b = 0` says that `a` is divisible by `b`, and `k % 1 = 0` that `k` is whole. What is made of whole numbers by adding, subtracting and multiplying is whole
  too, and a whole number of turns is `1`. Between two whole numbers there is no other, so `0 < k < 1` is rejected. If there are no more than 13 that can
  still be meant, they are listed, though some of them may be ruled out by something that was not found: `n (n + 1) % 2` is
  always `0` for a whole `n`, and is shown as `1 or 0`. With `:nolaws`, `x % 2` is something new each time it is typed.
* A comma puts several things on one line. They are said together or, if they do not fit, not at all.
* A macro is a name for such a line. `$C()` is built in, and is `$C(a = i, b = -a): a + b = 0, a b = 1`. So `$C()` says `i + (-i) = 0` and
  `i (-i) = 1`, and then `(2 + 3i)(1 - i)` is `5 + i`. `$C(j)` says it of `j`, and `$C(p, q)` of two names.

  `$H(a = i, b = j, c = k)` is built in too, and says `a^2 = -1, b^2 = -1, a b = c, b a = -c`: the quaternions. `$Dual(a = eps)` says `a^2 = 0, a != 0`, the dual
  numbers, and `$Split(a = h)` says `a^2 = 1, a != 1, a != -1`, the split-complex numbers.

  `$Phi(p = phi)` says `p^2 = p + 1, p > 0`: the golden ratio. `$Psi(p = psi)` says `p^2 = p + 1, p < 0`: the other number that fits the same equation.

  `$Slope(m = m, h = h)` says `m (-1)^(1/2) ((-1)^(2h) + 1) = (-1)^(2h) - 1, 0 <= h < 1`: a line that is `h` half turns round has the slope `m`. A slope does not tell a
  direction from its opposite, so `h` stops short of `1`. No number is the slope at `h = 1/2`. `$Polar(x = x, y = y, r = r, h = h)` says
  `r = (x^2 + y^2)^(1/2), x + y (-1)^(1/2) = r (-1)^h, 0 <= h < 2`: the size and the turn of a number, for real `x` and `y`. If both are `0`, `h` can be anything.

  `$Calculus(x = x, D = D, J = J, v = v)` says `D x - x D = 1, D J = 1, J D x = x, D v = 0, v != 0`: `D` finds slopes, `J` integrates from where `x` is `0`,
  and `v` is the function that is `1` everywhere, so `x^2 v` is `x^2` as a function. `J x^2 v` is `1/3 x^3 v`. `J` undoes `D` from one side only:
  `J D` is not `1`, and `1 - J D` reads off what stands at the start. `x J - J x = J^2`, integration by parts, follows. After `u x = a u, u v = 1`, `u` reads
  off at `a`, and `u J x^2 v` is `1/3 a^3`. Any other function has to be described by lines: its slope, that it commutes with `x`, and where it starts.
  No function is found that the lines do not name. `x r = 1, r x = 1` does not fit with `$Calculus()`, since `1/x` has no integral from `0`. To start at `1`,
  type the lines with `J D (x - 1) = x - 1` instead.

  For a second direction, say `$Calculus(y, E, K, v)` too, and `D y = y D, E x = x E, x y = y x`. `D` and `E` are then partial slopes. An unknown may be
  defined by its own integral: after `f = v + J f`, `D f` is `f`. An unknown that the lines settle is solved for:
  `h = x^2 v + K D^2 h`, `D^4 h = 0` and `K x = x K, K D = D K` give `h` as `2 t v + x^2 v`. `J K =? K J` is not settled, though both orders agree on `x^2 y v` once `J y = y J, K x = x K` is said.

  `$C()?` asks whether all that the macro says is so.

  Typing a line like that makes a macro. What it is called with are expressions. A parameter left out is its default, which may mention those
  before it, and any other name in it is one where the macro is used. A macro may use those made before it, but not itself.

  A name in a macro that is not in its brackets is its own. It has nothing to do with the same name outside, and is new every time the macro is used. So a macro with
  such names cannot be asked about with a `?`. To say something of an outside `u`, put it in the brackets, as in `$K(f, u = u): u f = 0`.

  `$Pi(p = pi)` brings in pi and nothing else. It is `$Calculus(), r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r, u x = u, u v = 1, p = 4 u J r v`: four times the area under
  `1/(1 + x^2)` from `0` to `1`. Until then `pi` is a name like any other.
* A function is a name for a value, as a macro is one for a line. `f(x, y): x^2 + y` makes one, for every `x` and `y`, and `f(3, 4)` is `13`. All parameters are
  filled in at once, so `f(y, x)` is `y^2 + x`. It is written out where it is called, and the laws know nothing of it. After `$Calculus()`, `D f(x) v` is
  the slope of it. A function can use only its parameters and functions defined before it, so not itself, nor any name from outside. `f` alone, as in `f + 5`, means nothing
  yet, except as an argument. A name that is already a value cannot become a function. `f(x) = x^2` with an `=` makes no function, and cannot be read unless `f` is
  one already. `:functions` lists them.

  A function can be an argument of another or of a macro, as in `twice(f, x): f(f(x))` and then `twice(square, 3)`. Whether a parameter is a function or a value, and what it takes, is found
  from how it is used (`Shape`), also through others: after `h(f): f(3)`, `k(f): h(f)` needs a function of one argument too. It is checked where it is called, before
  anything is filled in. A parameter that is not used can be anything. One parameter cannot be used in two ways, and nothing can be given to itself, as in
  `w(g): g(g)`, since that never ends. What a function gives is always a value. Nothing checks what a function comes to: a macro that is only true of real ones can be said of any.
* A scope is a name for all that can be made from some things: `F is made from x, r` is numbers, `x`, `r`, and what comes of adding, subtracting and
  multiplying those. What it is made from are expressions. Dividing by a number is fine, and dividing by anything else is not, so `1/x` is in it only if it
  is one of those things or can be made from them. Numbers are whole numbers and fractions, so `2^(1/2)` is not in it by itself.

  `x^2 + 3r in? F` asks whether something is in it (`Scopes`). It is if it is written so, if it was said to be the same as something that is, or if it comes to such
  a sum by the laws. The answer may have a condition, as `x/x in? F` is `yes, if x is not 0`. Products
  of up to six of the things are tried, or 200 products in all, and beyond that only whether every name in it is in the scope.

  It is `no` if nothing fits once it is taken to be in the scope. What is in it goes past whatever goes past all that the scope is made from. So after `$Calculus()`, `D` is
  not in what is made from `x`, since `D x` is not `x D`. And if all products come to sums of a few, as those of `i` do to `s + t i`, it has to be one of those sums, with
  fractions for `s` and `t`. If neither shows anything it is "not settled", as for a `y` that nothing is said of. Without the laws it is `no` only for what was said not to be in it.

  `y in F` says that something is in it, and `y !in F` that it is not. `!in?` asks. What was said to be in it is one more thing that others in it can be made from.

  `F` is not a value, and a name that is already one cannot become a scope. `is`, `made`, `from` and `in` are names anywhere else. A scope says nothing
  about what is in it, and no law uses one yet. `:scopes` lists them.
* `n is whole` says of what type something is, `n is? whole` asks, and `!is` and `!is?` do the same for the opposite (`Members`). The types are `whole`, `fraction`, `ordinary`
  and `any`, and each is part of the next. The `?` always goes on what stands between two things, and at the end only if nothing does, as in `$C()?`.

  `n is whole` says all that `n % 1 = 0` does. That something is a fraction or ordinary is kept, and used only to answer such questions and to reject lines that do not
  fit with it, as `q^2 = 2` after `q is fraction`. Something is not `ordinary` if no ordinary value fits it, as for `i`, `j` and `k` after `$H()`.

  A type is what is known. With laws an unknown is worked with as if it were ordinary, and `x is? ordinary` is then `not settled, but x is taken to be ordinary`. Without
  them nothing is assumed.

  What comes of adding, subtracting and multiplying things of a type is of that type too, and so is what is left over with `%`. Dividing fractions gives a fraction, `if q is not 0` unless
  that is known. With a whole `n`, `2^n` is a fraction, and whole after `n >= 0`. If only so many numbers fit, it is of a type that all of them are of: after `x^2 = 9`, `x` is
  whole, and after `x^3 = 1` that is not settled, since two of the three are not real. After `y % 1 = 1/2`, `y` is a fraction. Not seen: that `w` is one after `w u = 1` for a
  whole `u`. Without the laws only adding, subtracting and multiplying count.

  `x is y` cannot be read if `y` is no type, nor `x in y` if `y` is no scope, unless `is` or `in` was used as a name before.
* `for any a, whole b with b > 0: a b =? b a` asks whether something is so for every `a` and `b` of these types for which what comes after `with` is so. A type holds for the
  names after it up to the next one. Those names have nothing to do with the same names outside. Any other name is the one outside, and if it was never used before you are told so.

  Each name is taken as an unknown of its type of which nothing else is known, so what is found holds for all. The answer is `yes`, or `yes` with what has to be so for that. The laws are only for what
  is ordinary, so with a name of type `any` that is one of those conditions, unless no law was needed or the conditions say that it is a real number. Names of type `ordinary` are
  ordinary together. If it is not a plain `yes`, up to 120 choices of numbers are tried: about 20 small ones for each name, with `2^(1/2)` and
  `(-1)^(1/2)` for `ordinary` and `any`, those that fit if only so many do, and some near the numbers that a name is compared with. If all conditions are certainly so for one
  and what is asked is certainly not, the answer is `no, as with` that one. If neither shows anything it is "not settled": there may still be something for which it fails.

  Without the laws it is `yes` only if it follows from the lines. That it does not is no `no`. An example is given only if two whole numbers would be the same if it were so.

  What is not found that way is tried by induction, for each name of type `whole`. It has to be so for `0`, for `n + 1` if it is so for `n`, and for `n` if it is so for `n + 1`. That is all there is to
  whole numbers, so it needs no rule and works without the laws too. After `n >= 5` or `n < 3` it starts there and goes one way. A condition that says anything else of `n`, as `n != 7`, rules
  this out. All other names stay as they are, and one induction is never made inside of another. If it needs one, ask for that first and say what was shown as a rule.
* `for any a, b: a b = b a` without a `?` is a rule (`Always`). It can only be said and used with `:nolaws`, and after the `:` it can only have `=`. With the laws it is kept and does nothing.

  A rule is used wherever something typed or said has the shape of one of its sides, for values known to be of its types and if its conditions are known to be so. So one side has to have every
  name in it, and be more than a name. What it says is then one more line, and may give others something to be used on. After 300 uses in all it stops, and what was not found by then is "not settled".

  When it is said it is tried on the same numbers as a question, together with up to 20 uses of the rules before it, and rejected if it fails for any. That it is taken does not make it true: with
  others it can still lead to two whole numbers that are the same. If something typed gets there the answer is `nothing fits`, with the rule that was used last. The one to blame may be another.

  The tables without the laws are for whole numbers only, so `1/2 + 1/2 = 1` and `2 * (1/2) = 1` have to be said or follow from rules. `((-1)^a)^b = (-1)^(a b)` is rejected for `a = 2, b = 1/2` only
  after `for fraction a, b: a b = b a` and `for any x: 1^x = 1`.
* `:list` gives every line that was said, and under one with a macro what the macro says, with what it was called with in it. Those can be typed as they are, unless
  there are names in them that are the macro's own.
* `:macros`, `:undo`, `:clear`, `:quit`, and `:nolaws`, which answers by `NoLaws` instead.
* Lines can be given as arguments: `./calc "x = 2 - y" "(x+y)^2"`. In `cmd` use the quotes, since it takes out any `^` that has none.

## What the tests show

| question | answer |
|---|---|
| `x - x` | kept as written; reads as `0` |
| `x = -1/x` | no real number fits; with new pairs, `x * x = -1` |
| `x * x` or `x - x` for that `x`, among real numbers | nothing fits either, though `x` cancels |
| `x = -1/x` and `y = -1/y`, written separately | with new pairs, `x * y` squares to `1` and is neither `1` nor `-1`: the tessarines |
| the same three times over | the tricomplex numbers: three values with a product of zero, though no two of them have one |
| `e = e + e * e` | with new pairs, `e * e = 0` though `e` is not `0`; `(3 + e)^3 = 27 + 27 * e`, and the last `27` is the slope of `x^3` at `3` |
| two of those, `e` and `d` | `(3 + e + d)^3` has `18 * e * d`, and `18` is the slope of the slope |
| `p = p * p` | with new pairs, neither `0` nor `1`; `p` and `1 - p` cut everything into two halves that do not touch |
| `x = 1 - 1/x` | with new pairs, `x^3 = -1` though `x` is not `-1`; no real number fits |
| `i = -1/i` and `r = i/r` | with new pairs, `r^4 = -1`, and `r + 1/r` squares to `2` |
| `x = 1 + 1/x` | `1.618...` or `-0.618...` |
| `1/x` at `2`, moved thirty times over | every slope exactly |
| `(x * x - 4)/(x - 2)` at `2`, as `x` moves | `4`, with slope `1` |
| `x/(x * x)` at `0`, as `x` moves | nothing fits: the side has more zeros than the total |
| `(1/x) * x` at `0`, as `x` moves | nothing fits, since it asks for `1/0` there |
| random `(p * q)/q` at a zero of `q` | every slope is that of `p` |
| `y = x/y` at `x = 3` | slope `1/(2 * y)`, and settling which root `y` is settles the sign of its slope |
| the same at `x = 0` | not settled: the two roots meet |
| slopes of random entries, some of which mention themselves | agree with putting in small values, `e = e + e * e` |
| `x^5 - x - 1` inside a square round zero | five zeros, and one of them in a thin box round the real numbers from `1` to `2` |
| `x^2 - 2` in a box with `√2` a millionth inside its edge, then outside | one zero, then none |
| the same with `√2` on the edge | nothing fits |
| all zeros of `(x^2 - 2)^3 * (x - 1) * (x - 1001/1000)` | four, of which `√2` and `-√2` three times each |
| random zeros and poles in random loops, which may cross themselves | agrees with counting where the loop crosses a line |
| `x = x^5 - 1` | with new pairs, `x^5 = x + 1` and `1/x = x^4 - 1`; the one real number is `1.16730397826...` |
| `x = (x^3 + 1)/3` | three real numbers fit, and `x * x - 2` is always another of them; settling both leaves one |
| `x = 2/(x * x)` against `2^(1/3)` | same |
| `y = y^3 - √2` against that `√2` | same, whichever side it is |
| random loops made from known zeros | exactly the real ones fit |
| `x = y - 1` with `y = x * x` | `1.618...` or `-0.618...`, and `y` is `x + 1`, whichever is asked first |
| `x = y + 1` with `y = x + 1`, or three in a ring | nothing fits: they make `2`, or `3` |
| `x = x * x - y` with `y = y * y - x` | worked out together: `x` is `2` or `0`, and always the same as `y` |
| `x = x * x + y` with `y = 2 * y - x + x * x + 1` | nothing fits: together they make `1` |
| two such definitions, with a root of `2` in them or a division | each unknown still fits its definition |
| random pairs of definitions through one unknown | worked out together and going round through it give the same polynomial |
| `x = y - t` with `y = x * x`, as `t` moves | `x` moves by `1/(2 * x - 1)` |
| `x = x + 1` | nothing fits, and unrelated answers do not change |
| `x = 1/(1/(2 * x))` | nothing fits: `0` would, but for the `1/0` inside |
| `x = 1/(1/(x * x))` | `1`: cleared it is `x = x * x`, and `0` asks for `1/0` inside |
| `x = 1/(x - 1) + x/(x - 1)` | `1 + √2` or `1 - √2`; `1` is left out, since the first part is `1/0` there |
| `x = (2 * x)/x` | not settled: `2` fits, and at `0` it is `0/0`, which rules nothing out |
| `√10` against `√2 + √3` | greater, exactly |
| `√2 * √3` against a separate `√6` | same or opposite, until one is settled |
| `2^3 * 2^4` against `2^7` | same, by `3 + 4` against `7`; nothing is multiplied out |
| `2^3 * 3^4` against `648` | same: `3` of `2` and `4` of `3` |
| `2^125743` against `3^79335` | told exactly, by bounds on logarithms |
| `√2 * √3` with both positive, against `6^(1/2)` | same |
| `2^√2 * 2^(3 - √2)` against `2^3` | same, though neither power can be worked out by itself |
| `2^3 / 2^3` | its number is kept as `3 - 3` |
| four links of a quarter turn, round zero | one turn; labels for directions exist, for square roots and logarithms not |
| the same with any one link left out | labels exist for all of them |
| a loop beside zero | no turns; labels exist for all of them |
| three quarter turns in a ring | nothing fits: a contradiction, not a twist |
| two separate half turns in a ring | `-1`, `0` or `1`, since half a turn has no short way; if both are the same step, `-1` or `1` |
| two coupled pairs, once round | a twist; twice round is none, and can be undone through loops that all close |
| a square of half turns `a`, `b`, back `a`, back `b` | a twist, though which way each half turn goes is not settled |
| the same square by one pair | no twist |
| the same square with four unrelated half turns | either |
| the magic square: nine steps, six loops, two coupled systems | each loop can be given values, and so can any five; all six cannot |
| all sets of the fifteen such loops | none of five or fewer clash, and exactly ten sets of six do |
| the star of three systems: ten steps, five loops | all five clash |
| loops in one coupled system | always have values |
| random loops of links | agrees with counting quadrants, and with trying every choice of square roots |
| `2 + 2 = 5 = 3 + 3` as a debt and a spare, linked | all of it settles, and the flow brings both back |
| `x + 1 = x` as a flow round its loop | all of it circles |
| 1 to spare and 1 owed on a triangle | `2/3` goes straight and `1/3` the long way |
| the same sent straight, in one piece | what settles is the same, and `1/3` circles |
| a lone 1 on a loop that flips, as `x = 1 - x` | settles by halves; whole, it only turns over, and needs a counter |
| whole amounts, on random links that are plain or flip | with a loop that flips, all goes but odd or even; with none, the whole total stays |
| a lone 1 on a loop that multiplies by `g` | sending `1/(1 - g)` settles it, and the ledger finds the same for `x = 1 + g * x`; at `g = 1` nothing fits |
| `3 * 4` when both sides get 1 | `8` more: `7` along the links and `1` in the corner; at `+` there is no corner |
| `x * x = 2` from `1`, passing the debt round | `3/2`, `17/12`, `577/408`: each round leaves only its corner, and it never clears |
| `x * x = -1` in fractions | never settles; from `1` it stops at `0` |
| `2 + 2 = 5 = 3 + 3` with only the `5` free | the gap of 2 stays, wherever the middle is |
| random flows on random links | split in one way, the two parts perpendicular |
| `1/0` and `0/0` | nothing fits; nothing is ruled out |
| `3 - 3` and `5 - 5`, remembering | both have the value `0`, with `3` and with `5` on one zero: different |
| `(3 - 3) + 5`, remembering | `5`, with `3` on one zero beside it |
| `0 + 0`, `0 * 0`, `5 - 5` and `5 * 0`, remembering | `2` on one zero, `1` on two zeros, `5` on one zero, and the same with a one |
| `1/0`, `0/0`, `(5 * 0)/0` and `((1 * 1) * 0)/0`, remembering | `1` over one zero, `1`, `5`, and `1 * 1` |
| `5/(7 - 7)`, times `7 - 7` again, remembering | `5` |
| `0 - 0` and `2·0 - 2·0`, remembering | `0` and `2·0`: zeros that cancel stay, so the identity comes back exactly |
| `1 * 1`, `2 * 3` and `1 * 1 + 3`, remembering | `1` with two ones, `6` with two, and `3 + 1` with the second's two ones apart |
| `1 * 1 - 1` and `1 - 1 * 1`, remembering | `0^2` and `0^(1/2)` |
| `1^3` over `1`, `1^2`, `1^3` and `1^4`, remembering | `1 * 1`, `1`, `1`, and `1` owing a one |
| `1/1^2 - 1`, `(1/1^2) * 1^2` and `1/(1/1^2)`, remembering | `0`, `1` and `1 * 1` |
| random memories closed by `+` | undone from the result and the right side: one left side, or a few where zeros may have cancelled, as `0 - 0` and `(0 + 0) - 0` are both `0` |
| random ledgers, remembering | wherever both readings have a value, it is the same |
| `1/0` with no laws | a new value `ω` with `ω * 0 = 1`; `0 * ω` is not `1`, since order is not assumed; asked again, the same `ω` |
| `ω * (2 * 0)`, `2 * (ω * 0)` and `(ω * 2) * 0`, with no laws | `1`, `2`, and neither: `1` and `2` stay apart |
| `0/0` with no laws | could be anything |
| `1/2` against `2/4`, with no laws | different: each is new, and lowest terms would need a law |
| `(a + b) - b` and `(b + a) - b`, with no laws | `a`, found because it is there; the other is new |
| `x - x`, with no laws | not `0`, since `0 + x = x` is a law; it is new, with `(x - x) + x = x` |
| `x = x + 1`, and `x = y + 1` with `y = x + 1`, with no laws | both fit; `x` is `x + 1 + 1` and not `x + 2` |
| `x = 1/(1/(2 * x))`, with no laws | a new value, neither `0` nor `2 * x` |
| `x = -1/x`, with no laws | `x * x` is `-1`, as with new pairs |
| random books of every kind of line, with no laws | none makes two different whole numbers one |
| `(x + y)^2`, `(y + x)^2` and `x^2 + 2 * x * y + y^2` after `x = 2 - y`, ordinary | `4` each |
| `x/x`, `x * (1/x)` and `(1/x) * x`, ordinary | `1` if `x` is not `0`, the same, and `1` whatever `x` is |
| `x * (1/x)` once `2 * x = 0` is said, ordinary | not `1` any more: `1/x` is new |
| `x = 2 - y` with `y = 1/0`, ordinary | `(x + y)^2` is still `4` and `(y + x)^2` is new |
| random books with every number known, ordinary | no answer about ordinary values goes against the numbers |
| random books of definitions, ordinary | none is said to disagree |
| `i^2 = -1`, `j^2 = -1`, `i * j = k`, `j * i = -k`, ordinary | the quaternions: `j * k` is `i` and `k^2` is `-1` |
| random expressions in those, with divisions | agree with quaternions worked out by their four parts |
| `i * j = k` and `j * i = -k` alone, ordinary | `k` is `0`, since numbers do fit |
| `p * q - q * p = 1`, ordinary | `p^2 * q` is `q * p^2 + 2 * p` |
| `D * x - x * D = 1`, `D * J = 1` and `J * D * x = x`, ordinary | `x * J - J * x` is `J^2`: integration by parts |
| `1/(1 + a)` where `a^2 = 1` but `a` is not a number, ordinary | new, since `(1 + a) * (1 - a)` is `0` |
| `e^2 = 0` and `e` differs from `0`, ordinary | `1/(1 + e)` is `1 - e`, and `1/e` is new |
| `h^2 = 1` and `h` differs from `1` and `-1`, ordinary | `(1 + h) * (1 - h)` is `0`, and `1/(1 + h)` is new |
| random expressions in either, with divisions | agree with such numbers worked out by their two parts |
| `1/(x + e)` and `1/(x + i)`, with `i` of the quaternions, ordinary | `(x - e)/x^2`, and `(x - i)/(x^2 + 1)` |
| one over random mixtures of ordinary unknowns and `e`, `h` or `i` | agrees with the known formulas |
| `x * y` differs from `y * x`, ordinary | order matters for `x` and `y`, and grouping still holds |
| `2^x * 3^x` against `6^x`, ordinary | same |
| `(a^b)^c` against `a^(b * c)`, ordinary | not settled, since it is not always so |
| `((-3)^2)^x` against `(-3)^(2 * x)` and against `9^x`, ordinary | not settled, and the same |
| `2^i * 2^j` against `2^(i + j)`, with quaternions | not settled, since `i` and `j` do not go past each other |
| random products of powers, with letters in the exponents | no answer goes against numbers put in for the letters (`PowersTest`) |
| random lines such as `3 * n % 7 = 2`, and what `n % 4` can then be | agree with trying every number (`RestsTest`) |
| exchanging the sides of any pair | no answer changes before a measurement (`SwapTest`, on random ledgers) |

Comparison in `Reals` is exact. Bounds are narrowed until they exclude zero, or fall inside the smallest gap the values allow. Digits
are for reading only and never decide anything.

## Limits

* **Ordinary arithmetic only**, but for `NoLaws`, `Residues` and what is not ordinary in `Ordinary`.
* **That `Ordinary` is safe is tested and not proved.** When no ordinary values fit some lines, it takes a smallest set of them that
  cannot hold together and stops using the laws for the unknowns in it. There can be more than one such set, and which is taken depends on
  the order of the lines. If it cannot tell which unknowns are to blame, none is ordinary any more.
* **Where order matters, `Ordinary` may stop early.** Rules for words can go on for ever, and it stops after so much work. What it says still holds,
  but more is then "not settled". There it divides only by what it can find something to undo, by its rules or from the first eight powers of it, and works out only whole powers of it. Lines that
  numbers do fit are never read as being about order, even if both orders are written. Two values that no numbers fit are not taken to
  commute unless a line says so, not even two dual numbers.
* **Powers are put together only by adding exponents.** `(a^2)^(1/2) =? a` is not settled even after `a > 0`. More than 24 powers in one question are not compared with
  each other. No slope or integral of a power such as `2^x` is known.
* **`Ordinary` shows each unknown with all the numbers that fit it**, and not which go together. What the lines make can grow too large, and then it is "not settled".
* **`Above` settles few values.** After `x <= y, y <= x`, `x =? y` is `same`, but `x` is still shown as `x`. Only what is whole, or has a known power, is shown as the
  numbers that are left. Nothing but the calculator reads what is below what, and
  `:nolaws` keeps only that the two sides of a `<` differ. The root of an unknown is taken to be the positive one only if the unknown is known to be above zero.
* **`<` and `&` go by parts only for one letter with a square.** With two of them, such as two dual numbers, or if the parts are no fractions, it is "not settled". `a !& b` is
  kept of split-complex numbers, but not used, since it does not say which part differs. Where the mirror image of an unknown is not known, only sums are followed:
  after `x & 1, y & 1`, `x + y &? 1` is `yes`. After `x !& x`, `x =? 0` is not settled, though nothing else fits.
* **What `Residues` forgets.** From a result and its right side, the value of the left side is always known, but not always what it remembered:
  * `1/1` is `1` and owes nothing, so it is the same as `1^2/1`, as `0/0` is the same as `(1 * 0)/0`. Only values mix up counts, and only such a pair;
  * zeros that cancel stay, so `(0 + 0) - 0` and `0 - 0` are both `0`;
  * a sum of different counts that cancels or divides stands as one number with one `1`, and so does what owes when it cancels;
  * `7/7` is `1`, what cancels above a zero, as in `5/0 - 5/0`, is gone, and an exponent's ones are not kept.

  Order and grouping change what is remembered, never the value, and `2 * (1^2 - 1)` is not `2 * 1^2 - 2 * 1`. `0` leaves nothing alone: `5 + 0` is `5` with
  `1` on one zero. Not settled: opened pairs, entries that mention themselves, an exponent that remembers something (but for `0` itself), and a
  quotient whose memory never ends, such as `1/(1 + 0)`.
* **`NoLaws` says only what is the same.** It does not order, compare with real numbers or find slopes. Whether a book can ever make two
  whole numbers one there is tested and not proved, and so the code that would say so has never run. A completion that more than one value
  already there makes is "not settled", and one found stays found even if a second appears later. A completion with no value is new each
  time it is asked unless an earlier one is found.
* **Powers need a positive base** in `Counts`, and the order of powers with exponents that are not fractions is told only
  when every base leans the same way. `2^√2` against `3` is "not settled".
* **A sum is one base to a product.** `2^√2 + 2^√2` is not seen as `2 * 2^√2` when asked by `*`. The two levels are not yet
  combined in one question.
* **Whole powers are multiplied out only up to `256`** in the other two readings.
* **At most five independent pairs in one question** (`Algebra.MAX_PAIRS`). Past that the answer is "not settled". A loop counts by
  its degree: all that can come out differently, multiplied together, may come to `32`.
* **Unknowns defined through each other** are settled only if what they make says that every one of them is a polynomial in one. Each is
  tried as that one, but no mixture of them is, so a few that would need one are "not settled", and so are definitions that leave some
  unknowns free. A Gröbner basis can grow large, and past `20000` steps it is "not settled" too. The basis is not proved, and when the
  definitions clash, the sum that makes `1` is not given. Places that only fit by dividing by zero are left out of one unknown's loop, as
  `strip` in `Divided.lean` does, but not yet out of unknowns worked out together, where they leave the answer "not settled".
* **A loop that runs through an opened pair** is "not settled".
* **A zero that depends on the choice of sides** cannot be divided by, even for the choices where it is not zero. That is
  "not settled" too.
* **Only `CoupledLoops` and `Together` keep the order of `*`.** The other readings take every two pairs to commute, coupled or not.
* **Links read by one pair say no more than values.** If their directions agree, the nodes could always be given values, so a twist here is
  only ever the winding round zero. Links and values are not checked against each other.
* **`Together` needs steps whose square is a fraction**, and works out no probabilities.
* **`Slopes` is at one place at a time.** It gives values and not formulas, and needs `x` to have a value there. Several
  entries moving at once need small values beside it. A power's slope by its exponent needs a logarithm. A `0/0` is
  "not settled" if both parts stay zero for `64` powers, as in `(x - x)/(x - x)`, or if it is inside an opened pair or an entry that mentions
  itself.
* **`Around` needs a fraction in `x`** whose numbers rest on the unit's pair alone, so `x^2 - √2` is not counted, nor is anything with
  a root of `x` in it. A zero is given by a box and never as a value, even if it is a fraction.
* **No search.** Entries are worked out by one fixed method. Finding a short path between entries is not attempted, and an
  answer does not yet list the entries it relied on.

## Building

`mvn test` in the root folder. Java 25. The code is in the module `cott-ledger`, and `pom.xml` in the root holds the versions for every module.
