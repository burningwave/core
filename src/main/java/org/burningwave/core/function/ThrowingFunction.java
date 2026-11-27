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
 * A function that receives one argument and produces a result, and that can throw an exception.
 *
 * @param <T> the type of the argument
 * @param <R> the type of the result
 * @param <E> the type of the exception that can be thrown
 */
@FunctionalInterface
public interface ThrowingFunction<T, R, E extends Throwable> {


    /**
     * Applies the function.
     *
     * @param t the argument
     * @return the result
     * @throws E if the function throws it
     */
    R apply(T t) throws E;


    /**
     * Returns a function that applies another function to its argument and then this function to the result.
     *
     * @param <V> the type of the argument of the composed function
     * @param before the function to apply first
     * @return the composed function
     * @throws NullPointerException if {@code before} is {@code null}
     */
    default <V> ThrowingFunction<V, R, E> compose(ThrowingFunction<? super V, ? extends T, ? extends E> before) {
        Objects.requireNonNull(before);
        return (V v) -> apply(before.apply(v));
    }


    /**
     * Returns a function that applies this function and then another function to its result.
     *
     * @param <V> the type of the result of the composed function
     * @param after the function to apply to the result
     * @return the composed function
     * @throws NullPointerException if {@code after} is {@code null}
     */
    default <V> ThrowingFunction<T, V, E> andThen(ThrowingFunction<? super R, ? extends V, ? extends E> after) {
        Objects.requireNonNull(after);
        return (T t) -> after.apply(apply(t));
    }


    /**
     * Returns a function that returns its argument.
     *
     * @param <T> the type of the argument and of the result
     * @param <E> the type of the exception that can be thrown
     * @return the function
     */
    static <T, E extends Throwable> ThrowingFunction<T, T, E> identity() {
        return t -> t;
    }
}
