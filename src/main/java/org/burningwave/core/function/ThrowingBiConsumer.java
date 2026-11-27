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
 * An operation that receives two arguments and returns no result, and that can throw an exception.
 *
 * @param <P0> the type of the first argument
 * @param <P1> the type of the second argument
 * @param <E> the type of the exception that can be thrown
 */
@FunctionalInterface
public interface ThrowingBiConsumer<P0, P1, E extends Throwable> {

	/**
	 * Performs the operation.
	 *
	 * @param p0 the first argument
	 * @param p1 the second argument
	 * @throws E if the operation throws it
	 */
	void accept(P0 p0, P1 p1)  throws E;

    /**
     * Returns an operation that performs this operation and then another one with the same arguments.
     *
     * @param after the operation to perform after this one
     * @return the composed operation
     * @throws NullPointerException if {@code after} is {@code null}
     */
    default ThrowingBiConsumer<P0, P1, E> andThen(ThrowingBiConsumer<? super P0, ? super P1, ? extends E> after) {
        Objects.requireNonNull(after);
        return (p0, p1) -> {
            accept(p0, p1);
            after.accept(p0, p1);
        };
    }
}
