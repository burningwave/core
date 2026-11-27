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
 * A predicate of two arguments that can throw an exception.
 *
 * @param <T> the type of the first argument
 * @param <U> the type of the second argument
 * @param <E> the type of the exception that can be thrown
 */
@FunctionalInterface
public interface ThrowingBiPredicate<T, U, E extends Throwable> {


    /**
     * Evaluates the predicate.
     *
     * @param t the first argument
     * @param u the second argument
     * @return {@code true} if the arguments match the predicate
     * @throws E if the predicate throws it
     */
    boolean test(T t, U u) throws E;

    /**
     * Returns a predicate that is the short-circuiting logical AND of this predicate and another one.
     *
     * @param other the other predicate
     * @return the composed predicate
     * @throws NullPointerException if {@code other} is {@code null}
     */
    default ThrowingBiPredicate<T, U, E> and(ThrowingBiPredicate<? super T, ? super U, ? extends E> other) {
        Objects.requireNonNull(other);
        return (T t, U u) -> test(t, u) && other.test(t, u);
    }

    /**
     * Returns a predicate that is the logical negation of this predicate.
     *
     * @return the negated predicate
     */
    default ThrowingBiPredicate<T, U, E> negate() {
        return (T t, U u) -> !test(t, u);
    }

    /**
     * Returns a predicate that is the short-circuiting logical OR of this predicate and another one.
     *
     * @param other the other predicate
     * @return the composed predicate
     * @throws NullPointerException if {@code other} is {@code null}
     */
    default ThrowingBiPredicate<T, U, E> or(ThrowingBiPredicate<? super T, ? super U, ? extends E> other) {
        Objects.requireNonNull(other);
        return (T t, U u) -> test(t, u) || other.test(t, u);
    }
}
