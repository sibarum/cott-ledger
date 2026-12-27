# COTT ledger

**A calculator that was never taught complex numbers, and can do them anyway.**

Tell it that there is something called `i` whose square is `-1`:

```
> i^2 = -1
> (2 + 3i)(1 - i)
5 + i
> 1/(3 + 4i)
3/25 - 4/25 i
> (1 + i)^8
16
```

Any decent math program can do this, and many can do far more. What is interesting here is how it is done. Nothing in this
calculator says how to multiply two complex numbers, or how to divide them. It knows whole numbers, the ordinary laws of
algebra, and how to work out what follows from the things you tell it. The first line was all it needed.

The same goes for everything below: quaternions, derivatives, Taylor series, integrals. None of them is a feature. Each is a few
lines that you type.

*Every box on this page is a real session, and each one starts from nothing. A line with `=` tells the calculator something.
A line without one asks. A space means multiply.*

## Two numbers and no square root

You don't even have to mention the square root of `-1`. Ask for two numbers that add up to `0` and multiply to `1`:

```
> i + n = 0
> i n = 1
> i^2
-1
> (a + b i)(c + d i)
a c + a d i + b c i - b d
```

The first line makes `n` the same as `-i`. The second then says that `i` times `-i` is `1`, so `i^2` has to be `-1`. The last answer
is the rule for multiplying complex numbers, which textbooks often give as the definition. Here it is a consequence.

## Part of a turn

Multiply by `-1` and you face the other way: half a turn. So a power of `-1` can be read as so many half turns, and half of one, a quarter
turn, is another way to get a square root of `-1`:

```
> (-1)^(1/2)
(-1)^(1/2)
> ((-1)^(1/2))^2
-1
> (-4)^(1/2)
2*(-1)^(1/2)
> (-1)^(5/2) =? (-1)^(1/2)
same
```

Every number has a size and a direction, and the third answer shows both: size `2`, a quarter turn round. There are no angles in this, no degrees
and no `pi`. Going all the way round changes nothing. Nor does any power of `1`: `1^x` is `1`, whatever `x` is.

A number is only where it ends up, and does not remember how it got there. A root starts from the shortest way round to it, so `((-3)^2)^(1/2)` is
`3`. If you want every root, say it with a line: after `x^2 = 9`, `x` is `3 or -3`.

`$Polar(x, y)` says that `x` across and `y` up is `r` far away and `h` half turns round:

```
> $Polar(1, 1)
> r
2^(1/2)  ~  1.41421356237...
> h
1/4  ~  0.25
```

Where `h` is no fraction there is still a decimal. `$Slope(m, h)` is about the slope `m` of a line that is `h` half turns round, and it works
both ways:

```
> $Slope(4/3)
> h
h  ~  0.295167235300...
> $Slope(s, 1/3)
> s
3^(1/2)  ~  1.73205080756...
```

Both are only lines, and `:macros` shows them. The decimal comes from squaring, which doubles a turn: whether the result is above or below says
one binary digit of `h` after the other.

## Quaternions: when order matters

In 1843 William Rowan Hamilton found a number system with *three* square roots of `-1`. It has a price: `i j` and `j i` are not the
same. Today it is widely used to turn things in 3D graphics and to steer spacecraft.

```
> i^2 = -1, j^2 = -1, i j = k, j i = -k
no ordinary value fits i, j, k, so the order of * may matter there
> j k
i
> k^2
-1
> (1 + i)(1 + j)
1 + i + j + k
> (1 + j)(1 + i)
1 + i + j - k
> 1/(1 + i + j + k)
1/4 - 1/4 i - 1/4 j - 1/4 k
```

Look at the reply to the first line. Nobody told the calculator that this system is different. It noticed that no ordinary numbers
could fit, and stopped assuming that order doesn't matter. (It also stopped assuming that a product is zero only if one of its
sides is, which will be useful in a moment.) The rest of the multiplication table, such as `j k = i`, it worked out.

It can turn things, too. Multiply by `q` on one side and divide by it on the other, and the three directions trade places:

```
> i^2 = -1, j^2 = -1, i j = k, j i = -k
no ordinary value fits i, j, k, so the order of * may matter there
> q = (1 + i + j + k)/2
no ordinary value fits q, so the order of * may matter there
> q i / q
j
> q j / q
k
> q k / q
i
```

That is a third of a full turn, about the diagonal of a cube.

## Derivatives, from a number that is almost zero

Can something that isn't zero have a square that is? Not among ordinary numbers, and the calculator knows it:

```
> e^2 = 0
no ordinary value but 0 fits e, so it is 0; if not meant, try e != 0
> e
0
```

So insist:

```
> e^2 = 0, e != 0
no ordinary value fits e, so the order of * may matter there
> (x + e)^2
x^2 + 2 x e
> (x + e)^5
x^5 + 5 x^4 e
> (3 + e)^4
81 + 108 e
```

If you have taken calculus, look at what stands in front of `e`. The derivative of `x^2` is `2x`. The derivative of `x^5` is `5x^4`. The slope
of `x^4` at `3` is `108`.

Think of `e` as a nudge so small that its square is nothing at all. Nudge `x`, and the answer moves by the slope times the nudge. These
are the *dual numbers*, and software that needs exact derivatives often uses them. Quotients work just as well, with no quotient rule:

```
> e^2 = 0, e != 0
no ordinary value fits e, so the order of * may matter there
> 1/(x + e)
(x - e)/x^2
```

That is `1/x - (1/x^2) e`, and the derivative of `1/x` is indeed `-1/x^2`.

## Taylor series, by waiting longer to reach zero

If `e^2 = 0` gives the slope, what if `e` takes longer to vanish?

```
> e^6 = 0, e^5 != 0
no ordinary value fits e, so the order of * may matter there
> 1/(1 - e)
1 + e + e^2 + e^3 + e^4 + e^5
> 1/(1 + e)^2
1 - 2 e + 3 e^2 - 4 e^3 + 5 e^4 - 6 e^5
> 1/(1 - e - e^2)
1 + e + 2 e^2 + 3 e^3 + 5 e^4 + 8 e^5
```

These are Taylor series, up to the fifth power. All we did was ask for a division. The numbers in the last one are
`1, 1, 2, 3, 5, 8`: the Fibonacci numbers.

It works around any point, not only `0`:

```
> e^4 = 0, e^3 != 0
no ordinary value fits e, so the order of * may matter there
> (x + e)^5
x^5 + 5 x^4 e + 10 x^3 e^2 + 10 x^2 e^3
```

You can also bring series of your own. The calculator doesn't know what a sine is, but give it the first terms of sine over the first
terms of cosine and it finds those of the tangent:

```
> e^6 = 0, e^5 != 0
no ordinary value fits e, so the order of * may matter there
> (e - e^3/6 + e^5/120)/(1 - e^2/2 + e^4/24)
e + 1/3 e^3 + 2/15 e^5
```

## Mixing them

Since a number system is only a few lines, you can use several at once. The common ones have short names: `$C()` for the complex numbers,
`$H()` for the quaternions, `$Dual()` for the dual numbers, whose nudge is called `eps`, and `$Split()` for the *split-complex* numbers, where `h^2 = 1` although `h` is
neither `1` nor `-1`. They are only shorthand for lines you could type yourself, and `:macros` shows them.

Complex and dual numbers together give the slope of `x^3` at `i`, which is `3 i^2`, or `-3`:

```
> $C()
> $Dual()
no ordinary value fits eps, so the order of * may matter there
> (i + eps)^3
-i - 3 eps
```

Multiply `i` by the split-complex `h`, and you have another square root of `-1` that is not `i`:

```
> $C()
> $Split()
no ordinary value fits h, so the order of * may matter there
> (i h)^2
-1
> i h =? i
different
```

With quaternions and dual numbers you have to say how they get along, because nothing about either one settles it. Say that order
doesn't matter between them, and you have the *dual quaternions*, which robotics uses to describe turning and moving in one go:

```
> $H()
no ordinary value fits i, j, k, so the order of * may matter there
> $Dual()
no ordinary value fits eps, so the order of * may matter there
> eps i = i eps, eps j = j eps
> eps k =? k eps
same
> (1 + 2 eps i)(1 + 3 eps j)
1 + 2 i eps + 3 j eps
```

We never mentioned `k`. It is `i j`, so its answer follows. In the last line, a move along `i` and then one along `j` are multiplied, and the
moves add up, as they should.

## Functions

A name with brackets and a `:` makes a function:

```
> f(x, y): x^2 + y
> f(3, 4)
13
> f(4, 3)
19
> h(x, y): x y - y x
> $H()
no ordinary value fits i, j, k, so the order of * may matter there
> h(i, j)
2 k
```

There is no space before the bracket. With one, as in `a (b + 1)`, it is multiplication.

The `x` and `y` in it are its own, and have nothing to do with any other `x` and `y`. The second function says how much the order of two things
matters. For numbers it is always `0`.

A function can be given to another one, by its name:

```
> twice(f, x): f(f(x))
> square(t): t^2
> twice(square, 3)
81
> twice(5, 3)
cannot read that: twice needs a function of 1 argument for f, and 5 is not a function
```

You never say that `f` is a function. That it is used as one is enough.

## Make up your own

None of these systems is special to the calculator, so yours will do as well as the famous ones. Take two things that square to `1`, and let
swapping them flip the sign:

```
> a^2 = 1, b^2 = 1, a b = -b a
no ordinary value fits a, b, so the order of * may matter there
> (3a + 4b)^2
25
> (a b)^2
-1
```

The first answer is Pythagoras: go `3` one way and `4` the other, and the distance squared is `25`. The second is a square root of `-1`
that nobody asked for. You have found a small *Clifford algebra*.

Or let the order of two things differ by exactly `1`:

```
> D x - x D = 1
no ordinary value fits D, x, so the order of * may matter there
> D x^3 - x^3 D
3 x^2
```

There is the derivative of `x^3` again, by a completely different road. The same relation, up to a constant, sits at the heart of
quantum mechanics.

And if what you say cannot be true, it tells you:

```
> i^2 = -1
> i^2 = 1
Rejected! Reason: -1 and 1 would have to be the same
```

## Integrals, by undoing

That last `D` finds slopes. Integrating is the way back, so say that something undoes it:

```
> D x - x D = 1
no ordinary value fits D, x, so the order of * may matter there
> D J = 1
no ordinary value fits J, so the order of * may matter there
> J D x = x
> D v = 0, v != 0
no ordinary value fits v, so the order of * may matter there
> J x^2 v
1/3 x^3 v
> x J - J x =? J^2
same
```

`J` integrates. The third line says that it starts from where `x` is `0`, and `v` is the function that is `1` everywhere, so `x^2 v` is
`x^2` as a function. The integral of `x^2` is `x^3/3`, as it should be. The last answer is *integration by parts*, which we never mentioned.

`J` undoes `D`, but `D` does not undo `J`: once you take the slope of `x^2 + 7`, the `7` is gone. That is the `+ C` of every calculus class.

These lines have a short name too, `$Calculus()`. Add something that reads a function off at `a`, and you have the area under a curve:

```
> $Calculus()
no ordinary value fits x, D, J, v, so the order of * may matter there
> u x = a u, u v = 1
no ordinary value fits u, so the order of * may matter there
> u J x^2 v
1/3 a^3
```

Now describe two functions, `s` and `c`. The slope of `s` is `c`, the slope of `c` is `-s`, and they start at `0` and at `1`:

```
> $Calculus()
no ordinary value fits x, D, J, v, so the order of * may matter there
> D s - s D = c, D c - c D = -s
no ordinary value but 0 fits s, c, so they are 0; if not meant, try s != 0
> s c = c s, x s = s x, x c = c x
> J D s = s, J D c = c - 1 + J D
no ordinary value fits s, c, so the order of * may matter there
> J x c v
-v + c v + x s v
> (s^2 + c^2) v
v
```

Those are sine and cosine. The first answer is the integral of `x cos x`. The second says that `s^2 + c^2` is `1`, which is Pythagoras again.

## Above and below, and a number called pi

`<`, `<=`, `>` and `>=` say what is below what, and ask with a `?` after them:

```
> x^2 = 2
> x
2^(1/2)  ~  1.41421356237... or -2^(1/2)  ~  -1.41421356237...
> x > 0
> x
2^(1/2)  ~  1.41421356237...
> x <? 3/2
yes
```

The numbers around `i` have no order, and you are told so if you ask. With `h`, where `h^2 = 1`, some do. Whatever is made of `h` is two real numbers side by
side, what it is for `h = 1` and for `h = -1`, and it is above another if both are:

```
> i^2 = -1
> i <? 2i
no order: i^2 is below 0
> $Split()
no ordinary value fits h, so the order of * may matter there
> 2h <? 5
yes
> 0 <? h
no order: neither of 0 and h is above the other
```

What two complex numbers can have in common is the way they face. `a & b` says that `a` and `b` are less than a quarter turn apart. For real numbers
that is having the same sign, and `a < b` is `b - a & 1`. `!&` says that they are not, and both ask with a `?` after them:

```
> -2 &? -3
yes
> 2 &? -3
no
> i^2 = -1
> 2i &? 3i
yes
> i &? -i
no
> 1 + i &? 1
yes
> i !&? 1
yes
```

The golden ratio is the number above zero whose square is one more than itself, and that is all `$Phi()` says. `$Psi()` is the one below zero:

```
> $Phi()
> phi
(1 + 5^(1/2))/2  ~  1.61803398874...
> $Psi()
> psi
(1 - 5^(1/2))/2  ~  -0.618033988749...
> phi + psi
1
> phi^10 + psi^10
123
```

There is no pi until you ask for it:

```
> $Pi()
> pi
pi  ~  3.14159265358...
> pi^2/6
pi^2/6  ~  1.64493406684...
> pi <? 22/7
yes
> pi = 3
Rejected! Reason: pi is not 3
```

The calculator does not know pi. `$Pi()` is a macro you could have typed yourself, and `:macros` shows all of it:

`$Pi(p = pi): $Calculus(), r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r, u x = u, u v = 1, p = 4 u J r v`

So `r` is `1/(1 + x^2)`, `u` reads off at `1`, and pi is four times the area under `r` from `0` to `1`. No formula in powers of `x` gives that area, so
the calculator measures it. It does so for any such area:

```
> $Calculus()
no ordinary value fits x, D, J, v, so the order of * may matter there
> r (1 + x) = 1, (1 + x) r = 1, r x = x r
no ordinary value fits r, so the order of * may matter there
> u x = u, u v = 1
no ordinary value fits u, so the order of * may matter there
> area = u J r v
> area
area  ~  0.693147180559...
```

That is the logarithm of `2`.

The `x`, `r` and `u` in `$Pi` are its own. After `$Pi()` there is a `pi` and nothing else, and you can still say `x = 2`. A macro gives you only what is in its
brackets.

## Powers

The exponent can be anything. Powers of the same thing are multiplied by adding their exponents:

```
> 2^x 2^y
2^(x + y)
> 2^x 3^x =? 6^x
same
> a^b a^c =? a^(b + c)
same, if a is not 0
> (a^b)^c =? a^(b c)
not settled: they can be the same or different
```

The last one is not always so. `((-1)^2)^(1/2)` is `1`, and `(-1)^(2/2)` is `-1`.

With quaternions, exponents are added only if they go past each other:

```
> $H()
no ordinary value fits i, j, k, so the order of * may matter there
> 2^i 2^(3i) =? 2^(4i)
same
> 2^i 2^j =? 2^(i + j)
not settled: they can be the same or different
```

A real power of a number above zero is above zero, and has a size:

```
> $Pi()
> 2^pi
2^pi  ~  8.82497782707...
> x < 3
> 2^x <? 8
yes
```

If you know the power, you know the exponent:

```
> 2^x = 8
> x
3, if x is a real number
```

Without that there are others, which also turn.

## What is left over

`7 % 2` is what is left of `7` after taking away as many twos as fit. So `x % 2 = 0` says that `x` is even, and `k % 1 = 0` that `k` is a whole number:

```
> 7 % 2
1
> x % 6 = 4
> x % 2
0
> x % 4
2 or 0
> k % 1 = 0
> 1^k
1
> 0 < k <= 3
> k
3 or 2 or 1
> k != 2
> k
3 or 1
```

What is left over is never below zero, so `-1 % 3` is `2`.

## What can be made from what

A scope is a name for everything that can be made from a few things by adding, subtracting and multiplying. Numbers are always in it:

```
> F is made from x
> 3x^2 + 1/2 in? F
yes
> y in? F
not settled: nothing found so far puts y in F
> y = x + 1
> y in? F
yes
> 1/x in? F
not settled: nothing found so far puts 1/x in F
```

Nothing puts `y` in `F` at first, but a later line does. So "not settled" is not `no`. That is only for what no line could put there:

```
> $H()
no ordinary value fits i, j, k, so the order of * may matter there
> Complexes is made from i
> Quaternions is made from i, j, k
> i in? Quaternions
yes
> j in? Complexes
no
> j^2 in? Complexes
yes
```

It goes by what a thing comes to, and not by how it is written. `j^2` is `-1`, and that is a number.

## What kind of number

You can also ask of what type something is: `whole`, `fraction`, `ordinary` or `any`. Each is part of the next, so `3` is all four.

```
> x = 2 - y
> x is? whole
not settled: nothing found so far says whether x is whole
> x is? ordinary
not settled, but x is taken to be ordinary
> y is whole
> x is? whole
yes
> y = 1/2
Rejected! Reason: y is not 1/2
```

Nobody said that `x` is ordinary. It is worked with as if it were, as you would do yourself, but if you ask, you are told that this is not known.
Without a `?` the same words say it, and `!is` says the opposite.

## Is it always so?

`for` asks whether something is so for everything of a type:

```
> for any a, b: a b =? b a
yes, if a and b are ordinary
> for fraction a, b: (-1)^a (-1)^b =? (-1)^(a + b)
yes
> for fraction a, b: ((-1)^a)^b =? (-1)^(a b)
no, as with a = 2, b = 1/2
```

`any` means anything at all, and there are things for which the order of `*` matters. So the first answer has a condition. One example is enough
for a `no`, and you are given it. Conditions of your own come after `with`:

```
> for whole n: 2^n is? whole
no, as with n = -1
> for whole n with n >= 0: 2^n is? whole
yes
```

Without a `?` it is a rule. The calculator has laws of its own, so rules are for `:nolaws`, where nothing holds but what you say:

```
> :nolaws
no laws: only the lines as written
> for fraction a, b: (-1)^a (-1)^b = (-1)^(a + b)
> 1/2 + 1/3 = 5/6
> (-1)^(1/2) (-1)^(1/3) =? (-1)^(5/6)
same
> for any x: x * 0 = 0
> w = 1/0
Rejected! Reason: "for any x: x * 0 = 0" with x = w does not fit with the rest
```

So it is that rule which leaves no room for `1/0`.

A rule for every whole number need not be taken on trust. Say what a power is, that things can be grouped in any way, and what `0` and `1` do:

```
> :nolaws
no laws: only the lines as written
> z^0 = 1
> for whole n: z^(n + 1) = z^n z
> for any x: x * 1 = x
> for any x: x + 0 = x
> for any x, y, w: (x y) w = x (y w)
> for any x, y, w: (x + y) + w = x + (y + w)
> for whole m, n with n >= 0: z^m z^n =? z^(m + n)
yes, by induction on n
```

It is so for `0`, and if it is so for one number then for the next, so it is so for all of them. Leave out any of those lines and it no longer follows.

## More than one direction

A function of both `x` and `y` has a slope in each direction. So say `$Calculus()` twice, with other names the second time, and that the two
directions leave each other alone:

```
> $Calculus()
no ordinary value fits x, D, J, v, so the order of * may matter there
> $Calculus(y, E, K, v)
no ordinary value fits y, E, K, so the order of * may matter there
> D y = y D, E x = x E, x y = y x
> D x^2 y^3 v
2 x y^3 v
> E x^2 y^3 v
3 x^2 y^2 v
> (D^2 + E^2) (x^3 - 3 x y^2) v
0
```

`D` is the slope along `x` and `E` the slope along `y`: these are *partial derivatives*. The last answer says that `x^3 - 3 x y^2` solves Laplace's
equation, which describes steady heat and electric fields.

An equation can also be about a function that nobody has named yet. This `f` is `1` plus its own integral:

```
> $Calculus()
no ordinary value fits x, D, J, v, so the order of * may matter there
> f = v + J f
no ordinary value fits f, so the order of * may matter there
> D f
f
> J x f
-f + v + x f
```

It is its own slope and starts at `1`, so `f` is the exponential function, `e^x`.

Heat works the same way. Let `h` start as `x^2`, and let it change in time as fast as it bends in space. The last thing we say is that `h`
is a polynomial in `x`, of degree less than `4`:

```
> $Calculus()
no ordinary value fits x, D, J, v, so the order of * may matter there
> $Calculus(t, E, K, v)
no ordinary value fits t, E, K, so the order of * may matter there
> D t = t D, E x = x E, x t = t x, K x = x K, K D = D K
> h = x^2 v + K D^2 h
no ordinary value fits h, so the order of * may matter there
> E h =? D^2 h
same
> h
h
> D^4 h = 0
> h
2 t v + x^2 v
```

The answer is `x^2 + 2t`. Before that last hint it could say no more of `h` than its name, and it was right not to: what it had been told did
not rule out others.

## So what does it know?

It would be too much to say that it knows nothing. It was given:

* exact arithmetic with whole numbers and fractions;
* the laws of algebra, such as `a (b + c) = a b + a c`;
* general methods for working out what a set of equations implies;
* that a square of a real number is never below zero, and what follows from that when things are compared;
* that powers of the same thing are multiplied by adding their exponents;
* what a whole number is, and that there is none between one and the next;
* how to read `D` and `J` as a slope and an area, and how to measure such an area;
* a habit of doubt: a law is used only where nothing shows that it fails, and when no ordinary numbers fit, it gives up as little as it can.

It was not given a multiplication table for complex numbers or quaternions, a rule for derivatives or integrals, or a formula for
Taylor series. Those are in the relationships themselves. That may be the best reason to play with it: you can see how little you have to say
before a whole number system appears.

There are limits, and you will meet them:

* Series stop at the seventh power when you divide by something with `e` in it. Past that it says `not settled`.
* It has no sine, logarithm or other such functions, only what you tell it about them. It works with `+`, `-`, `*`, `/`, `%` and powers.
* It knows no slope of `2^x` or `e^x` as a power. The exponential function above was described by lines.
* With quaternions as the base, only whole powers are worked out: `(1 + i)^2`, but not `(1 + i)^(1/2)`.
* It integrates only with functions that you have described. It will not find you a new one.
* Grouping always holds in these systems, so the octonions, where it doesn't, are out of reach.
* When it can't work something out, it says so. Its answers are checked by many tests, but the method behind them has not been
  proved correct.

If you need to get work done, use a grown-up computer algebra system. If you want to see where the numbers come from, stay a while.

## Try it

You need [Java 25](https://jdk.java.net/25/) and [Maven](https://maven.apache.org/).

```sh
git clone https://github.com/sibarum/cott-ledger.git
cd cott-ledger
mvn compile
./calc
```

In PowerShell or the Windows command prompt, the last line is `.\calc`. Then type any of the lines above, without the `>`. `:clear` starts over, `:undo` takes back
the last thing you said, and `:help` lists the rest.

Some things to try:

* `x = 1 + 1/x`, and then `x`. You may know the answer.
* `w = 1/0`, and then `w 0`.
* `w^2 + w + 1 = 0`, and then `w^3`.
* `i^2 = -1, j^2 = 1, i j = k, j i = -k`. One sign differs from the quaternions. What is `k^2`?

## Going deeper

The calculator is the front door of a larger experiment: a ledger that keeps expressions exactly as they are written, with several
ways to read them. One of those readings, for use from Java, *is* made for slopes, but the calculator doesn't use it.

* [The reference](docs/reference.md) covers the full calculator, every reading, what the tests show, and all the limits.
* [cott-lean](https://github.com/sibarum/cott-lean) holds the ideas being tested, and proofs of some of them.

## License

Code is under the [Apache License 2.0](LICENSE), and text, this page included, is under [CC BY 4.0](LICENSE-docs).
