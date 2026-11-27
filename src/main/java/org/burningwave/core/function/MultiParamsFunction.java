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
import java.util.function.Function;

/**
 * A function that receives any number of arguments and produces a result.
 *
 * @param <R> the type of the result
 */
public interface MultiParamsFunction<R> {

	/**
	 * Applies the function.
	 *
	 * @param objects the arguments
	 * @return the result
	 */
	public R apply(Object... objects);

    /**
     * Returns a function that applies this function and then another function to its result.
     *
     * @param <V> the type of the result of the composed function
     * @param after the function to apply to the result
     * @return the composed function
     * @throws NullPointerException if {@code after} is {@code null}
     */
    default <V> Function<Object[], V> andThen(Function<? super R, ? extends V> after) {
    	Objects.requireNonNull(after);
    	return (objects) -> after.apply(apply(objects));
    }
}
