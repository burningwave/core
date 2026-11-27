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
package org.burningwave.core;

/**
 * Code that receives any number of parameters and returns a value: the classes built by the
 * {@link org.burningwave.core.classes.CodeExecutor} from source code implement it.
 */
@SuppressWarnings("unchecked")
@FunctionalInterface
public interface Executable {


	/**
	 * Executes the code and returns the value cast to the expected type.
	 *
	 * @param <T> the type of the value
	 * @param parameters the parameters
	 * @return the value returned by the code
	 * @throws Throwable if the code throws it
	 */
	public default <T> T executeAndCast(Object... parameters) throws Throwable {
    	return (T)execute(parameters);
    }

    /**
     * Executes the code.
     *
     * @param parameters the parameters
     * @return the value returned by the code
     * @throws Throwable if the code throws it
     */
    public Object execute(Object... parameters) throws Throwable;


}
