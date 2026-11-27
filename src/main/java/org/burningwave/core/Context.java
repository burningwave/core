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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A map of parameters, each identified by an enum constant.
 */
@SuppressWarnings("unchecked")
public class Context implements Closeable {
	/**
	 * The parameters, by name.
	 */
	protected Map<Enum<?>, Object> context;

	/**
	 * Creates an empty context.
	 */
	protected Context() {
		context = new ConcurrentHashMap<>();
	}

	/**
	 * Creates an empty context.
	 *
	 * @return the new context
	 */
	public static Context create() {
		return new Context();
	}

	/**
	 * Sets a parameter, or removes it if the value is {@code null}.
	 *
	 * @param name the name of the parameter
	 * @param parameter the value of the parameter
	 * @return this context
	 */
	public Context put(Enum<?> name, Object parameter) {
		if (parameter != null) {
			context.put(name, parameter);
		} else {
			context.remove(name);
		}
		return this;
	}

	/**
	 * Returns a parameter.
	 *
	 * @param <T> the type of the parameter
	 * @param name the name of the parameter
	 * @return the value of the parameter, or {@code null} if it is not set
	 */
	public <T> T get(Enum<?> name) {
		return ((T)context.get(name));
	}

	/**
	 * Removes all the parameters and releases the context.
	 */
	@Override
	public void close() {
		context.clear();
		context = null;
	}
}