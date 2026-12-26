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

The same goes for everything below: quaternions, derivatives, Taylor series. None of them is a feature. Each is a line
or two that you type.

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
`$H()` for the quaternions, `$D()` for the dual numbers, and `$S()` for the *split-complex* numbers, where `h^2 = 1` although `h` is
neither `1` nor `-1`. They are only shorthand for lines you could type yourself, and `:macros` shows them.

Complex and dual numbers together give the slope of `x^3` at `i`, which is `3 i^2`, or `-3`:

```
> $C()
> $D()
no ordinary value fits e, so the order of * may matter there
> (i + e)^3
-i - 3 e
```

Multiply `i` by the split-complex `h`, and you have another square root of `-1` that is not `i`:

```
> $C()
> $S()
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
> $D()
no ordinary value fits e, so the order of * may matter there
> e i = i e, e j = j e
> e k =? k e
same
> (1 + 2 e i)(1 + 3 e j)
1 + 2 i e + 3 j e
```

We never mentioned `k`. It is `i j`, so its answer follows. In the last line, a move along `i` and then one along `j` are multiplied, and the
moves add up, as they should.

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
nothing fits, so this was left out: with what was said before, the lines make -1 and 1 one
```

## So what does it know?

It would be too much to say that it knows nothing. It was given:

* exact arithmetic with whole numbers and fractions;
* the laws of algebra, such as `a (b + c) = a b + a c`;
* general methods for working out what a set of equations implies;
* a habit of doubt: a law is used only where nothing shows that it fails, and when no ordinary numbers fit, it gives up as little as it can.

It was not given a multiplication table for complex numbers or quaternions, a rule for derivatives, or a formula for Taylor series. Those
are in the relationships themselves. That may be the best reason to play with it: you can see how little you have to say
before a whole number system appears.

There are limits, and you will meet them:

* Series stop at the seventh power when you divide by something with `e` in it. Past that it says `not settled`.
* It has no sine, logarithm or other such functions. It works with `+`, `-`, `*`, `/` and powers.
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
