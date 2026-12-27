# To do

What is planned and not built yet. The [reference](reference.md) says what there is now.

## `for`: rules about more than one value

`for` says or asks something about every value of a type. What is typed is meant, so a type is a requirement: a rule is used only where the
type is known, and where it is not known the answer is "not settled".

```
for any x: x + 0 = x
for fraction a, b: (-1)^a (-1)^b = (-1)^(a + b)
for any a, whole b, ordinary c: ...
for whole n with n > 0: ... =? ...
```

The types are `whole`, `fraction`, `ordinary` and `any`. Each is part of the next, so `3` is all four. A type holds for the names after it up to the
next type. Names of type `ordinary` in one `for` are ordinary together, since `i` and `j` each go past numbers but not past each other.

1. [x] **`is` and `in`**, with `!is`, `is?`, `!is?` and the same for `in`. The reference says how they work.
2. [x] **Types from the lines**: from how something is made, from the numbers that fit it, and from what is left over. Not seen yet: after `w u = 1` with
   a whole `u`, `w` is a fraction.
3. [x] **Read the head of a `for`**, with mixed types and conditions after `with`. A name that is not in the head is the one outside.
4. [x] **Ask with `for`**, as in `for any a, b: a b =? b a`. The answer is `yes`, what has to be so for that, or `no` with an example.
5. [x] **Say rules with `for`**, with `:nolaws` only. A rule is tried on a few numbers when it is said, and used wherever something has the shape of a side.

With `:nolaws`, the rule for `(-1)^a (-1)^b` above is used for `1/2` and `1/3`, and `for fraction a, b: ((-1)^a)^b = (-1)^(a b)` is rejected for
`a = 2, b = 1/2` once it was said that fractions commute and that `1^x = 1`.

## After that

6. [ ] **Keep what is known apart from what is assumed.** After `x = 2 - y`, `x` and `y` are of type `any`, since nothing says more. With laws they are
   still worked with as if they were ordinary, until something shows that they are not, as anyone reading that line would. That is an
   assumption and not a type: `x is? ordinary` is "not settled, but assumed", and `x is? whole` is "not settled". A type in a `for` is
   met only by what is known. With `:nolaws` nothing is assumed.
7. [x] **Induction** for `for whole n`, so that a rule can be proved from smaller ones. Not done: one induction inside of another.
8. [ ] **Rules that say more than `=`**, such as `for whole n: n (n + 1)/2 is whole`, and rules with the laws.

## On hold

* `undefined`, for a name that no line says anything of yet. Only a macro could still use it, as in `$Pi(undefined p = pi)`, and it may not be needed at all.
* `reject "reason"`. It does little without a conditional.
* A conditional. It needs a third way for a condition that is not settled.
* `x ~? y`, which would compare decimals. They can show that two values differ, but not that they are the same.
* `real` as a type, between `fraction` and `ordinary`.
