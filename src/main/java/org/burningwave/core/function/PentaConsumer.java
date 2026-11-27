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
 * An operation that receives five arguments and returns no result.
 *
 * @param <P0> the type of the first argument
 * @param <P1> the type of the second argument
 * @param <P2> the type of the third argument
 * @param <P3> the type of the fourth argument
 * @param <P4> the type of the fifth argument
 */
@FunctionalInterface
public interface PentaConsumer<P0, P1, P2, P3, P4> {

	/**
	 * Performs the operation.
	 *
	 * @param p0 the first argument
	 * @param p1 the second argument
	 * @param p2 the third argument
	 * @param p3 the fourth argument
	 * @param p4 the fifth argument
	 */
	public abstract void accept(P0 p0, P1 p1, P2 p2, P3 p3, P4 p4);

    /**
     * Returns an operation that performs this operation and then another one with the same arguments.
     *
     * @param after the operation to perform after this one
     * @return the composed operation
     * @throws NullPointerException if {@code after} is {@code null}
     */
    default PentaConsumer<P0, P1, P2, P3, P4> andThen(PentaConsumer<? super P0, ? super P1, ? super P2, ? super P3, ? super P4> after) {
        Objects.requireNonNull(after);
        return (p0, p1, p2, p3, p4) -> {
            accept(p0, p1, p2, p3, p4);
            after.accept(p0, p1, p2, p3, p4);
        };
    }

}