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
 * A predicate of one argument that can throw an exception.
 *
 * @param <T> the type of the argument
 * @param <E> the type of the exception that can be thrown
 */
@FunctionalInterface
public interface ThrowingPredicate<T, E extends Throwable> {

    /**
     * Evaluates the predicate.
     *
     * @param t the argument
     * @return {@code true} if the arguments match the predicate
     * @throws E if the predicate throws it
     */
    boolean test(T t) throws E;

    /**
     * Returns a predicate that is the short-circuiting logical AND of this predicate and another one.
     *
     * @param other the other predicate
     * @return the composed predicate
     * @throws NullPointerException if {@code other} is {@code null}
     */
    default ThrowingPredicate<T, E> and(ThrowingPredicate<? super T, ? extends E> other) {
        Objects.requireNonNull(other);
        return (t) -> test(t) && other.test(t);
    }

    /**
     * Returns a predicate that is the logical negation of this predicate.
     *
     * @return the negated predicate
     */
    default ThrowingPredicate<T, E> negate() {
        return (t) -> !test(t);
    }

    /**
     * Returns a predicate that is the short-circuiting logical OR of this predicate and another one.
     *
     * @param other the other predicate
     * @return the composed predicate
     * @throws NullPointerException if {@code other} is {@code null}
     */
    default ThrowingPredicate<T, E> or(ThrowingPredicate<? super T, ? extends E> other) {
        Objects.requireNonNull(other);
        return (t) -> test(t) || other.test(t);
    }

    /**
     * Returns a predicate that tests whether its argument is equal to an object, according to
     * {@link Object#equals(Object)}, or is {@code null} if the object is {@code null}.
     *
     * @param <T> the type of the argument
     * @param <E> the type of the exception that can be thrown
     * @param targetRef the object to compare with
     * @return the predicate
     */
    static <T, E extends Throwable> ThrowingPredicate<T, E> isEqual(Object targetRef) {
        return (null == targetRef)
                ? Objects::isNull
                : object -> targetRef.equals(object);
    }
}

