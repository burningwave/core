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


import static org.burningwave.core.assembler.StaticComponentContainer.Cache;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.stream.Collectors;

import org.burningwave.core.function.Executor;


/**
 * Finds constructors and creates instances through them, also when they are not accessible. The constructor is chosen
 * among the ones of the class whose parameters accept the types of the arguments, preferring an exact match; the found
 * constructors are cached. The arguments of a varargs constructor can be passed one by one:
 * <pre>{@code
 * MyService service = Constructors.newInstanceOf(MyService.class, "configuration");
 * }</pre>
 * The component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#Constructors}.
 */
@SuppressWarnings("unchecked")
public class Constructors extends Members.Handler.OfExecutable<Constructor<?>, ConstructorCriteria>  {

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Constructors}.
	 *
	 * @return the new component
	 */
	public static Constructors create() {
		return new Constructors();
	}

	/**
	 * Creates an instance of a class through the constructor that accepts the types of the arguments, invoked through
	 * the reflection API. If no constructor matches, this method throws an {@link Exception}, even though it does not
	 * declare it.
	 *
	 * @param <T> the type of the instance
	 * @param targetClass the class
	 * @param arguments the arguments
	 * @return the new instance
	 */
	public <T> T newInstanceOf(
		Class<?> targetClass,
		Object... arguments
	) {
		Constructor<?> ctor = findFirstAndMakeItAccessible(targetClass, Classes.retrieveFrom(arguments));
		if (ctor == null) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Constructor not found in {}", targetClass.getName());
		}
		return Executor.get(() -> {
			return (T)Classes.newInstance(
				ctor,
				getArgumentArray(
					ctor,
					this::getArgumentListWithArrayForVarArgs,
					ArrayList::new,
					arguments
				)
			);
		});
	}

	/**
	 * Creates an instance of a class through the constructor that accepts the types of the arguments, invoked through a
	 * method handle.
	 *
	 * @param <T> the type of the instance
	 * @param targetClass the class
	 * @param arguments the arguments
	 * @return the new instance
	 */
	public <T> T newInstanceDirectOf(
		Class<?> targetClass,
		Object... arguments
	) {
		Class<?>[] argsType = Classes.retrieveFrom(arguments);
		Members.Handler.OfExecutable.Box<Constructor<?>> methodHandleBox = findDirectHandleBox(targetClass, argsType);
		return Executor.get(() -> {
				Constructor<?> ctor = methodHandleBox.getExecutable();
				return (T)methodHandleBox.getHandler().invokeWithArguments(
					getFlatArgumentList(ctor, ArrayList::new, arguments)
				);
			}
		);
	}

	/**
	 * Returns the only constructor of a class whose parameters accept the given types, made accessible: among more
	 * constructors, the one whose parameter types exactly match. If more than one constructor matches, this method
	 * throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param targetClass the class
	 * @param argumentTypes the types of the arguments
	 * @return the constructor, or {@code null} if no constructor matches
	 */
	public Constructor<?> findOneAndMakeItAccessible(Class<?> targetClass, Class<?>... argumentTypes) {
		Collection<Constructor<?>> members = findAllAndMakeThemAccessible(targetClass, argumentTypes);
		if (members.size() == 1) {
			return members.stream().findFirst().get();
		} else if (members.size() > 1) {
			Collection<Constructor<?>> membersThatMatch = searchForExactMatch(members, argumentTypes);
			if (membersThatMatch.size() == 1) {
				return membersThatMatch.stream().findFirst().get();
			}
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(
				"Found more than one of constructor with argument types {} in {} class",
				String.join(", ", Arrays.asList(argumentTypes).stream().map(cls -> cls.getName()).collect(Collectors.toList())),
				targetClass.getName()
			);
		}
		return null;
	}

	/**
	 * Returns the first constructor of a class whose parameters accept the given types, made accessible: among more
	 * constructors, the first one whose parameter types exactly match, if any.
	 *
	 * @param targetClass the class
	 * @param inputParameterTypesOrSubTypes the types of the arguments
	 * @return the constructor, or {@code null} if no constructor matches
	 */
	public Constructor<?> findFirstAndMakeItAccessible(Class<?> targetClass, Class<?>... inputParameterTypesOrSubTypes) {
		Collection<Constructor<?>> members = findAllAndMakeThemAccessible(targetClass, inputParameterTypesOrSubTypes);
		if (members.size() == 1) {
			return members.stream().findFirst().get();
		} else if (members.size() > 1) {
			Collection<Constructor<?>> membersThatMatch = searchForExactMatch(members, inputParameterTypesOrSubTypes);
			if (!membersThatMatch.isEmpty()) {
				return membersThatMatch.stream().findFirst().get();
			}
			return members.stream().findFirst().get();
		}
		return null;
	}

	/**
	 * Returns all the constructors of a class whose parameters accept the given types, made accessible. Without types,
	 * the constructors with a single varargs parameter are returned too.
	 *
	 * @param targetClass the class
	 * @param inputParameterTypesOrSubTypes the types of the arguments
	 * @return the constructors found
	 */
	public Collection<Constructor<?>> findAllAndMakeThemAccessible(
		Class<?> targetClass,
		Class<?>... inputParameterTypesOrSubTypes
	) {
		String cacheKey = getCacheKey(targetClass, "all constructors by input parameters assignable from", inputParameterTypesOrSubTypes);
		ClassLoader targetClassClassLoader = Classes.getClassLoader(targetClass);
		return Cache.uniqueKeyForConstructors.getOrUploadIfAbsent(targetClassClassLoader, cacheKey, () -> {
			ConstructorCriteria criteria = ConstructorCriteria.withoutConsideringParentClasses().parameterTypesAreAssignableFrom(inputParameterTypesOrSubTypes);
			if (inputParameterTypesOrSubTypes != null && inputParameterTypesOrSubTypes.length == 0) {
				criteria.or().parameter((parameters, idx) -> parameters.length == 1 && parameters[0].isVarArgs());
			}
			return findAllAndApply(
				criteria,
				targetClass,
				(member) ->
					setAccessible(member, true)
			);
		});
	}

	/**
	 * Returns all the constructors of a class, made accessible.
	 *
	 * @param targetClass the class
	 * @return the constructors found
	 */
	public Collection<Constructor<?>> findAllAndMakeThemAccessible(
		Class<?> targetClass
	) {
		String cacheKey = getCacheKey(targetClass, "all constructors");
		ClassLoader targetClassClassLoader = Classes.getClassLoader(targetClass);
		Collection<Constructor<?>> members = Cache.uniqueKeyForConstructors.getOrUploadIfAbsent(
			targetClassClassLoader, cacheKey, () -> {
				return findAllAndApply(
					ConstructorCriteria.withoutConsideringParentClasses(), targetClass, (member) ->
					setAccessible(member, true)
				);
			}
		);
		return members;
	}

	/**
	 * Returns the method handle of the constructor of a class that accepts the given types, found through a lookup with
	 * full access to the class.
	 *
	 * @param targetClass the class
	 * @param inputParameterTypesOrSubTypes the types of the arguments
	 * @return the method handle
	 */
	public MethodHandle findDirectHandle(Class<?> targetClass, Class<?>... inputParameterTypesOrSubTypes) {
		return findDirectHandleBox(targetClass, inputParameterTypesOrSubTypes).getHandler();
	}

	private Members.Handler.OfExecutable.Box<Constructor<?>> findDirectHandleBox(Class<?> targetClass, Class<?>... inputParameterTypesOrSubTypes) {
		String nameForCaching = retrieveNameForCaching(targetClass);
		String cacheKey = getCacheKey(targetClass, "equals " + nameForCaching, inputParameterTypesOrSubTypes);
		ClassLoader targetClassClassLoader = Classes.getClassLoader(targetClass);
		Members.Handler.OfExecutable.Box<Constructor<?>> entry =
			(Box<Constructor<?>>)Cache.uniqueKeyForExecutableAndMethodHandle.get(targetClassClassLoader, cacheKey);
		if (entry == null) {
			Constructor<?> ctor = findFirstAndMakeItAccessible(targetClass, inputParameterTypesOrSubTypes);
			entry = findDirectHandleBox(
				ctor, targetClassClassLoader, cacheKey
			);
		}
		return entry;
	}

	@Override
	MethodHandle retrieveMethodHandle(MethodHandles.Lookup consulter, Constructor<?> constructor) throws NoSuchMethodException, IllegalAccessException {
		return consulter.findConstructor(
			constructor.getDeclaringClass(),
			MethodType.methodType(void.class, constructor.getParameterTypes())
		);
	}

	@Override
	String retrieveNameForCaching(Constructor<?> constructor) {
		return retrieveNameForCaching(constructor.getDeclaringClass());
	}

	String retrieveNameForCaching(Class<?> cls) {
		return Classes.retrieveSimpleName(cls.getName());
	}
}
