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
package org.burningwave.core.classes;



import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.function.Predicate;

/**
 * Retrieves the members declared by a class, filtered through a predicate: the {@link Classes} component implements it,
 * retrieving the members through the JVM driver, so they include the ones that the reflection API hides.
 */
public interface MembersRetriever {

	/**
	 * Returns the only field declared by a class that matches a predicate: if more than one field matches, this method
	 * throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param cls the class
	 * @param predicate the predicate
	 * @return the field, or {@code null} if no field matches
	 */
	public default Field getDeclaredField(Class<?> cls, Predicate<Field> predicate) {
		Collection<Field> members = getDeclaredFields(cls, predicate);
		if (members.size() > 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("More than one member found for class {}", cls.getName());
		}
		return members.stream().findFirst().orElse(null);
	}

	/**
	 * Returns the only method declared by a class that matches a predicate: if more than one method matches, this
	 * method throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param cls the class
	 * @param predicate the predicate
	 * @return the method, or {@code null} if no method matches
	 */
	public default Method getDeclaredMethod(Class<?> cls, Predicate<Method> predicate) {
		Collection<Method> members = getDeclaredMethods(cls, predicate);
		if (members.size() > 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("More than one member found for class {}", cls.getName());
		}
		return members.stream().findFirst().orElse(null);
	}

	/**
	 * Returns the only constructor of a class that matches a predicate: if more than one constructor matches, this
	 * method throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param <T> the type of the class
	 * @param cls the class
	 * @param predicate the predicate
	 * @return the constructor, or {@code null} if no constructor matches
	 */
	public default <T> Constructor<T> getDeclaredConstructor(Class<T> cls, Predicate<Constructor<T>> predicate) {
		Collection<Constructor<T>> members = getDeclaredConstructors(cls, predicate);
		if (members.size() > 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("More than one member found for class {}", cls.getName());
		}
		return members.stream().findFirst().orElse(null);
	}

	/**
	 * Returns the fields declared by a class that match a predicate.
	 *
	 * @param cls the class
	 * @param memberPredicate the predicate
	 * @return the fields
	 */
	public default Collection<Field> getDeclaredFields(Class<?> cls, Predicate<Field> memberPredicate) {
		Collection<Field> members = new HashSet<>();
		for (Field member : getDeclaredFields(cls)) {
			if (memberPredicate.test(member)) {
				members.add(member);
			}
		}
		return members;
	}



	/**
	 * Returns the constructors of a class that match a predicate.
	 *
	 * @param <T> the type of the class
	 * @param cls the class
	 * @param predicate the predicate
	 * @return the constructors
	 */
	public default <T> Collection<Constructor<T>> getDeclaredConstructors(Class<T> cls, Predicate<Constructor<T>> predicate) {
		Collection<Constructor<T>> members = new HashSet<>();
		for (Constructor<T> member : getDeclaredConstructors(cls)) {
			if (predicate.test(member)) {
				members.add(member);
			}
		}
		return members;
	}



	/**
	 * Returns the methods declared by a class that match a predicate.
	 *
	 * @param cls the class
	 * @param memberPredicate the predicate
	 * @return the methods
	 */
	public default Collection<Method> getDeclaredMethods(Class<?> cls, Predicate<Method> memberPredicate) {
		Collection<Method> members = new HashSet<>();
		for (Method member : getDeclaredMethods(cls)) {
			if (memberPredicate.test(member)) {
				members.add(member);
			}
		}
		return members;
	}

	/**
	 * Returns the fields declared by a class.
	 *
	 * @param cls the class
	 * @return the fields
	 */
	public Field[] getDeclaredFields(Class<?> cls);

	/**
	 * Returns the constructors of a class.
	 *
	 * @param <T> the type of the class
	 * @param cls the class
	 * @return the constructors
	 */
	public <T> Constructor<T>[] getDeclaredConstructors(Class<T> cls);

	/**
	 * Returns the methods declared by a class.
	 *
	 * @param cls the class
	 * @return the methods
	 */
	public Method[] getDeclaredMethods(Class<?> cls);

}