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

import static org.burningwave.core.assembler.StaticComponentContainer.Fields;
import static org.burningwave.core.assembler.StaticComponentContainer.Methods;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * An object whose fields and methods can be accessed by name, also when they are not accessible: the classes generated
 * by the {@link org.burningwave.core.classes.ClassFactory} implement it unless the virtualization is disabled, so that
 * their members can be used without casting them.
 */
public interface Virtual {

	/**
	 * Returns the value of a field of this object through the reflection API, as
	 * {@link org.burningwave.core.classes.Fields#get(Object, String)} does.
	 *
	 * @param <T> the type of the value
	 * @param fieldName the name of the field
	 * @return the value of the field
	 */
	default <T> T getValueOf(String fieldName) {
		return Fields.get(this, fieldName);
	}

	/**
	 * Returns the value of a field of this object through the JVM driver, as
	 * {@link org.burningwave.core.classes.Fields#getDirect(Object, String)} does.
	 *
	 * @param <T> the type of the value
	 * @param fieldName the name of the field
	 * @return the value of the field
	 */
	default <T> T getDirectValueOf(String fieldName) {
		return Fields.getDirect(this, fieldName);
	}

	/**
	 * Invokes a method of this object through the reflection API, as
	 * {@link org.burningwave.core.classes.Methods#invoke(Object, String, Object...)} does.
	 *
	 * @param <T> the type of the result
	 * @param methodName the name of the method
	 * @param parameters the arguments
	 * @return the result of the method
	 */
	default <T> T invoke(String methodName, Object... parameters) {
		return Methods.invoke(this, methodName, parameters);
	}

	/**
	 * Invokes a method of this object through a method handle, as
	 * {@link org.burningwave.core.classes.Methods#invokeDirect(Object, String, Object...)} does.
	 *
	 * @param <T> the type of the result
	 * @param methodName the name of the method
	 * @param parameters the arguments
	 * @return the result of the method
	 */
	default <T> T invokeDirect(String methodName, Object... parameters) {
		return Methods.invokeDirect(this, methodName, parameters);
	}

	/**
	 * Returns the values of all the fields of this object through the reflection API, as
	 * {@link org.burningwave.core.classes.Fields#getAll(Object)} does.
	 *
	 * @return the values, mapped by field
	 */
	default Map<Field, ?> getAllValues() {
		return Fields.getAll(this);
	}

	/**
	 * Returns the values of all the fields of this object through the JVM driver, as
	 * {@link org.burningwave.core.classes.Fields#getAllDirect(Object)} does.
	 *
	 * @return the values, mapped by field
	 */
	default Map<Field, ?> getAllDirectValues() {
		return Fields.getAllDirect(this);
	}
}