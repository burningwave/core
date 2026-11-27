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

import java.lang.reflect.Executable;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import org.burningwave.core.Criteria;
import org.burningwave.core.classes.Members.Handler;
import org.burningwave.core.function.TriPredicate;

/**
 * The base class of the criteria that select methods and constructors, which adds conditions on their parameters.
 *
 * @param <E> the type of the methods or constructors
 * @param <C> the type of the criteria
 * @param <T> the type of the test context
 */
@SuppressWarnings("unchecked")
public abstract class ExecutableMemberCriteria<
	E extends Executable,
	C extends ExecutableMemberCriteria<E, C, T>,
	T extends Criteria.TestContext<E, C>
> extends MemberCriteria<E, C, T> {

	/**
	 * Adds a condition on the types of the parameters.
	 *
	 * @param predicate the predicate, which receives the types of the parameters
	 * @return this criteria
	 */
	public C parameterTypes(final Predicate<Class<?>[]> predicate) {
		this.predicate = concat(
			this.predicate,
			(context, member) -> predicate.test(member.getParameterTypes())
		);
		return (C)this;
	}


	/**
	 * Adds a condition that is true if the parameters accept arguments of the given types, that is if each parameter
	 * type is the given type or a supertype of it; a {@code null} type matches any parameter. Without types, the
	 * condition selects the members without parameters.
	 *
	 * @param argumentsClasses the types of the arguments
	 * @return this criteria
	 */
	public C parameterTypesAreAssignableFrom(Class<?>... argumentsClasses) {
		return parameterTypesMatch(
			(argClasses, paramTypes, innerIdx) ->
				(argClasses.get(innerIdx) == null || Classes.isAssignableFrom(paramTypes[innerIdx], argClasses.get(innerIdx))),
			argumentsClasses
		);
	}

	/**
	 * Adds a condition that is true if the types of the parameters are the given types, primitive types and their
	 * wrappers being equal; a {@code null} type matches any parameter.
	 *
	 * @param argumentsClasses the types of the parameters
	 * @return this criteria
	 */
	public C parameterTypesExactlyMatch(Class<?>... argumentsClasses) {
		return parameterTypesMatch(
			(argClasses, paramTypes, innerIdx) ->
				(argClasses.get(innerIdx) == null || Classes.getClassOrWrapper(paramTypes[innerIdx]).equals(Classes.getClassOrWrapper(argClasses.get(innerIdx)))),
			argumentsClasses
		);
	}

	/**
	 * Adds a condition that is true if the parameters accept the given arguments, as
	 * {@link #parameterTypesAreAssignableFrom(Class...)} does with the types of the arguments.
	 *
	 * @param arguments the arguments
	 * @return this criteria
	 */
	public C parameterTypesAreAssignableFromTypesOf(Object... arguments) {
		return parameterTypesAreAssignableFrom(Classes.retrieveFrom(arguments));
	}

	/**
	 * Adds a condition on the types of the given arguments: despite its name, it currently behaves as
	 * {@link #parameterTypesAreAssignableFromTypesOf(Object...)}, so the parameter types can also be supertypes of the
	 * types of the arguments.
	 *
	 * @param arguments the arguments
	 * @return this criteria
	 */
	public C parameterTypesExactlyMatchTypesOf(Object... arguments) {
		return parameterTypesAreAssignableFrom(Classes.retrieveFrom(arguments));
	}

	private C parameterTypesMatch(TriPredicate<List<Class<?>>, Class<?>[], Integer> predicate, Class<?>... arguments) {
		if (arguments == null) {
			arguments = new Class<?>[]{null};
		}
		Class<?>[] argumentsClasses = arguments;
		if (argumentsClasses != null && argumentsClasses.length > 0) {
			List<Class<?>> argumentsClassesAsList = Arrays.asList(argumentsClasses);
			for (int i = 0; i < argumentsClasses.length; i++) {
				final int index = i;
				this.predicate = concat(
					this.predicate,
					(context, member) -> {
						Parameter[] memberParameter = member.getParameters();
						if (memberParameter.length > 1 &&
							memberParameter[memberParameter.length - 1].isVarArgs() &&
							(memberParameter.length - 1) > argumentsClassesAsList.size()
						) {
							return false;
						}
						Class<?>[] memberParameterTypes = Handler.OfExecutable.retrieveParameterTypes(member, argumentsClassesAsList);
						if (argumentsClassesAsList.size() == memberParameterTypes.length) {
							if (context.getCriteria().getClassSupplier() == null) {
								return predicate.test(argumentsClassesAsList, memberParameterTypes, index);
							} else {
								return predicate.test(context.getCriteria().retrieveUploadedClasses(argumentsClasses), memberParameterTypes, index);
							}
						} else {
							return false;
						}
					}
				);
				if (index < arguments.length - 1) {
					and();
				}
			}
		} else {
			parameterTypes(
				parameters ->
				parameters.length == 0
			);
		}
		return (C)this;
	}

	/**
	 * Adds a condition that is true if at least one of the parameter types matches a predicate.
	 *
	 * @param predicate the predicate, which receives the types of the parameters and the index of the type to test
	 * @return this criteria
	 */
	public C parameterType(final BiPredicate<Class<?>[], Integer> predicate) {
		this.predicate = concat(
			this.predicate,
			getPredicateWrapper(
				(criteria, member) -> member.getParameterTypes(),
				(criteria, array, index) -> predicate.test(array, index)
			)
		);
		return (C)this;
	}


	/**
	 * Adds a condition that is true if at least one of the parameter types matches a predicate that also receives the
	 * classes passed to {@link #useClasses(Class...)}.
	 *
	 * @param predicate the predicate, which receives a map from each class passed to {@link #useClasses(Class...)} to
	 * the same class loaded by the class loader of the search, the types of the parameters and the index of the type to
	 * test
	 * @return this criteria
	 */
	public C parameterType(final TriPredicate<Map<Class<?>, Class<?>>, Class<?>[], Integer> predicate) {
		this.predicate = concat(
			this.predicate,
			getPredicateWrapper(
				(context, member) -> member.getParameterTypes(),
				(context, array, index) -> predicate.test(context.getCriteria().getUploadedClasses(), array, index)
			)
		);
		return (C)this;
	}


	/**
	 * Adds a condition that is true if at least one of the parameters matches a predicate.
	 *
	 * @param predicate the predicate, which receives the parameters and the index of the parameter to test
	 * @return this criteria
	 */
	public C parameter(final BiPredicate<Parameter[], Integer> predicate) {
		this.predicate = concat(
			this.predicate,
			getPredicateWrapper(
				(testContext, member) -> member.getParameters(),
				(testContext, array, index) -> predicate.test(array, index)
			)
		);
		return (C)this;
	}

	/**
	 * Adds a condition that is true if at least one of the parameters matches a predicate that also receives the
	 * classes passed to {@link #useClasses(Class...)}.
	 *
	 * @param predicate the predicate, which receives a map from each class passed to {@link #useClasses(Class...)} to
	 * the same class loaded by the class loader of the search, the parameters and the index of the parameter to test
	 * @return this criteria
	 */
	public C parameter(final TriPredicate<Map<Class<?>, Class<?>>, Parameter[], Integer> predicate) {
		this.predicate = concat(
			this.predicate,
			getPredicateWrapper(
				(testContext, member) -> member.getParameters(),
				(testContext, array, index) -> predicate.test(testContext.getCriteria().getUploadedClasses(), array, index)
			)
		);
		return (C)this;
	}
}
