/*
 * This file is part of Burningwave Core.
 *
 * Author: Roberto Gentili
 *
 * Hosted at: https://github.com/burningwave/core
 *
 * --
 *
 * The MIT License (MIT)
 *
 * Copyright (c) 2019 Roberto Gentili
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without
 * limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial
 * portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO
 * EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN
 * AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE
 * OR OTHER DEALINGS IN THE SOFTWARE.
 */
package org.burningwave.core.function;


import java.util.Objects;


/**
 * A predicate of five arguments.
 *
 * @param <P0> the type of the first argument
 * @param <P1> the type of the second argument
 * @param <P2> the type of the third argument
 * @param <P3> the type of the fourth argument
 * @param <P4> the type of the fifth argument
 */
@FunctionalInterface
public interface PentaPredicate<P0, P1, P2, P3, P4> {

    /**
     * Evaluates the predicate.
     *
     * @param p0 the first argument
     * @param p1 the second argument
     * @param p2 the third argument
     * @param p3 the fourth argument
     * @param p4 the fifth argument
     * @return {@code true} if the arguments match the predicate
     */
    boolean test(P0 p0, P1 p1, P2 p2, P3 p3, P4 p4);

    /**
     * Returns a predicate that is the short-circuiting logical AND of this predicate and another one.
     *
     * @param other the other predicate
     * @return the composed predicate
     * @throws NullPointerException if {@code other} is {@code null}
     */
    default PentaPredicate<P0, P1, P2, P3, P4> and(PentaPredicate<? super P0, ? super P1, ? super P2, ? super P3, ? super P4> other) {
        Objects.requireNonNull(other);
        return (P0 p0, P1 p1, P2 p2, P3 p3, P4 p4) -> test(p0, p1, p2, p3, p4) && other.test(p0, p1, p2, p3, p4);
    }

    /**
     * Returns a predicate that is the logical negation of this predicate.
     *
     * @return the negated predicate
     */
    default PentaPredicate<P0, P1, P2, P3, P4> negate() {
        return (P0 p0, P1 p1, P2 p2, P3 p3, P4 p4) -> !test(p0, p1, p2, p3, p4);
    }

    /**
     * Returns a predicate that is the short-circuiting logical OR of this predicate and another one.
     *
     * @param other the other predicate
     * @return the composed predicate
     * @throws NullPointerException if {@code other} is {@code null}
     */
    default PentaPredicate<P0, P1, P2, P3, P4> or(PentaPredicate<? super P0, ? super P1, ? super P2, ? super P3, ? super P4> other) {
        Objects.requireNonNull(other);
        return (P0 p0, P1 p1, P2 p2, P3 p3, P4 p4) -> test(p0, p1, p2, p3, p4) || other.test(p0, p1, p2, p3, p4);
    }
}
