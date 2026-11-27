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

import static org.burningwave.core.assembler.StaticComponentContainer.Classes;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

import org.burningwave.core.Criteria;
import org.burningwave.core.function.TriPredicate;

/**
 * A criteria that selects the methods of a class:
 * <pre>{@code
 * MethodCriteria criteria = MethodCriteria.forEntireClassHierarchy().name("execute"::equals).and().parameterTypesAreAssignableFrom(String.class);
 * Collection<Method> methods = Methods.findAllAndMakeThemAccessible(criteria, MyClass.class);
 * }</pre>
 */
@SuppressWarnings("resource")
public class MethodCriteria extends ExecutableMemberCriteria<
	Method, MethodCriteria, Criteria.TestContext<Method, MethodCriteria>
> {
	private MethodCriteria() {
		super();
	}

	/**
	 * Creates a criteria that does not scan the superclasses of the class where the search starts.
	 *
	 * @return the new criteria
	 */
	public static MethodCriteria withoutConsideringParentClasses() {
		return byScanUpTo((lastClassInHierarchy, currentScannedClass) -> {
            return lastClassInHierarchy.equals(currentScannedClass);
        });
	}

	@Override
	Function<Class<?>, Method[]> getMembersSupplierFunction() {
		return  Classes::getDeclaredMethods;
	}

	/**
	 * Creates a criteria that scans the whole hierarchy of the class where the search starts, up to {@link Object}.
	 *
	 * @return the new criteria
	 */
	public static MethodCriteria forEntireClassHierarchy() {
		return new MethodCriteria();
	}

	/**
	 * Creates a criteria that stops scanning the hierarchy after the first class that matches a predicate, which also
	 * receives the classes passed to {@link #useClasses(Class...)}.
	 *
	 * @param predicate the predicate, which receives a map from each class passed to {@link #useClasses(Class...)} to
	 * the same class loaded by the class loader of the search, the class where the search started and the class being
	 * scanned
	 * @return the new criteria
	 */
	public static MethodCriteria byScanUpTo(TriPredicate<Map<Class<?>, Class<?>>, Class<?>, Class<?>> predicate) {
		return new MethodCriteria().scanUpTo(predicate);
	}

	/**
	 * Creates a criteria that stops scanning the hierarchy after the first class that matches a predicate.
	 *
	 * @param predicate the predicate, which receives the class where the search started and the class being scanned
	 * @return the new criteria
	 */
	public static MethodCriteria byScanUpTo(BiPredicate<Class<?>, Class<?>> predicate) {
		return new MethodCriteria().scanUpTo(predicate);
	}

	/**
	 * Creates a criteria that stops scanning the hierarchy after the first class that matches a predicate.
	 *
	 * @param predicate the predicate, which receives the class being scanned
	 * @return the new criteria
	 */
	public static MethodCriteria byScanUpTo(Predicate<Class<?>> predicate) {
		return new MethodCriteria().scanUpTo(predicate);
	}

	/**
	 * Adds a condition on the return type of the method.
	 *
	 * @param predicate the predicate, which receives the return type of the method
	 * @return this criteria
	 */
	public MethodCriteria returnType(final Predicate<Class<?>> predicate) {
		this.predicate = concat(
			this.predicate,
			(context, member) -> predicate.test(member.getReturnType())
		);
		return this;
	}
}