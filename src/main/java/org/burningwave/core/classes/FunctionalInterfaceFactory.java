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

import java.lang.reflect.Executable;

/**
 * Creates functional interfaces bound to methods and constructors through {@link java.lang.invoke.LambdaMetafactory},
 * which are almost as fast as direct calls, even for methods and constructors that are not accessible. The functional
 * interfaces are cached.
 * <p>
 * For an instance method, the functional interface receives the target object as its first parameter. Up to two
 * parameters the functional interfaces are the ones of {@code java.util.function}, such as
 * {@link java.util.function.Function} and {@link java.util.function.BiFunction}; with more parameters they are
 * interfaces generated at runtime, such as {@code org.burningwave.core.function.FunctionFor3Parameters}, which extend
 * {@link org.burningwave.core.function.MultiParamsFunction} and the like. For example:
 * <pre>{@code
 * Function<Object, String> toString = componentSupplier.getFunctionalInterfaceFactory()
 *     .getOrCreate(Object.class, "toString");
 * String text = toString.apply(object);
 * }</pre>
 * The functional interface factory is supplied by
 * {@link org.burningwave.core.assembler.ComponentSupplier#getFunctionalInterfaceFactory()}.
 */
public interface FunctionalInterfaceFactory {

	/**
	 * Creates a functional interface factory. Usually it is not called directly: it is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getFunctionalInterfaceFactory()}.
	 *
	 * @param classFactory the class factory that generates the functional interfaces with more than two parameters
	 * @return the new functional interface factory
	 */
	public static FunctionalInterfaceFactory create(ClassFactory classFactory) {
		return new FunctionalInterfaceFactoryImpl(classFactory);
	}

	/**
	 * Returns a functional interface bound to a constructor: a {@link java.util.function.Supplier} if it has no
	 * parameters, otherwise a function. If no constructor matches, this method throws an {@link Exception}, even though
	 * it does not declare it.
	 *
	 * @param <T> the type of the functional interface
	 * @param targetClass the class
	 * @param argumentTypes the types of the arguments of the constructor
	 * @return the functional interface
	 */
	public <T> T getOrCreate(Class<?> targetClass, Class<?>... argumentTypes);

	/**
	 * Returns a functional interface bound to a method, chosen according to its signature as
	 * {@link #getOrCreate(java.lang.reflect.Executable)} does. If no method matches, this method throws an
	 * {@link Exception}, even though it does not declare it.
	 *
	 * @param <T> the type of the functional interface
	 * @param targetClass the class, whose hierarchy is searched for the method
	 * @param methodName the name of the method
	 * @param argumentTypes the types of the arguments of the method
	 * @return the functional interface
	 */
	public <T> T getOrCreate(Class<?> targetClass, String methodName, Class<?>... argumentTypes);

	/**
	 * Returns a functional interface bound to a method or to a constructor, chosen according to its signature. For a
	 * method without parameters: a {@link Runnable} if it returns nothing and a {@link java.util.function.Supplier} if
	 * it returns a value, or, for an instance method, a {@link java.util.function.Consumer}, a
	 * {@link java.util.function.Predicate} or a {@link java.util.function.Function} that receive the target object. For
	 * a method with parameters: a consumer if it returns nothing, a predicate if it returns a boolean and a function
	 * otherwise. For a constructor: a supplier if it has no parameters, otherwise a function.
	 *
	 * @param <F> the type of the functional interface
	 * @param executable the method or the constructor
	 * @return the functional interface
	 */
	public <F> F getOrCreate(Executable executable);

	/**
	 * Returns a function bound to a method.
	 *
	 * @param <T> the type of the function
	 * @param targetClass the class, whose hierarchy is searched for the method
	 * @param methodName the name of the method
	 * @param argumentTypes the types of the arguments of the method
	 * @return the function
	 */
	public <T> T getOrCreateFunction(Class<?> targetClass, String methodName, Class<?>... argumentTypes);

	/**
	 * Returns a predicate bound to a method that returns a boolean.
	 *
	 * @param <T> the type of the predicate
	 * @param targetClass the class, whose hierarchy is searched for the method
	 * @param methodName the name of the method
	 * @param argumentTypes the types of the arguments of the method
	 * @return the predicate
	 */
	public <T> T getOrCreatePredicate(Class<?> targetClass, String methodName, Class<?>... argumentTypes);

	/**
	 * Returns a consumer bound to a method.
	 *
	 * @param <T> the type of the consumer
	 * @param targetClass the class, whose hierarchy is searched for the method
	 * @param methodName the name of the method
	 * @param argumentTypes the types of the arguments of the method
	 * @return the consumer
	 */
	public <T> T getOrCreateConsumer(Class<?> targetClass, String methodName, Class<?>... argumentTypes);

	/**
	 * Returns a supplier bound to a method without parameters: a {@link java.util.function.Supplier} for a static
	 * method, a {@link java.util.function.Function} that receives the target object for an instance method.
	 *
	 * @param <T> the type of the supplier
	 * @param targetClass the class, whose hierarchy is searched for the method
	 * @param methodName the name of the method
	 * @return the supplier
	 */
	public <T> T getOrCreateSupplier(Class<?> targetClass, String methodName);

	/**
	 * Returns the function interface with a given number of parameters, generating it if needed, in the default class
	 * loader of the class factory.
	 *
	 * @param <T> the type of the interface
	 * @param parametersCount the number of parameters
	 * @return the interface
	 */
	public <T> Class<T> loadOrBuildAndDefineFunctionSubType(int parametersCount);

	/**
	 * Returns the function interface with a given number of parameters, generating it if needed, in a class loader.
	 *
	 * @param <T> the type of the interface
	 * @param classLoader the class loader, or {@code null} for the default class loader of the class factory
	 * @param parametersLength the number of parameters
	 * @return the interface
	 */
	public <T> Class<T> loadOrBuildAndDefineFunctionSubType(ClassLoader classLoader, int parametersLength);

	/**
	 * Returns the consumer interface with a given number of parameters, generating it if needed, in the default class
	 * loader of the class factory.
	 *
	 * @param <T> the type of the interface
	 * @param parametersCount the number of parameters
	 * @return the interface
	 */
	public <T> Class<T> loadOrBuildAndDefineConsumerSubType(int parametersCount);

	/**
	 * Returns the consumer interface with a given number of parameters, generating it if needed, in a class loader.
	 *
	 * @param <T> the type of the interface
	 * @param classLoader the class loader, or {@code null} for the default class loader of the class factory
	 * @param parametersLength the number of parameters
	 * @return the interface
	 */
	public <T> Class<T> loadOrBuildAndDefineConsumerSubType(ClassLoader classLoader, int parametersLength);

	/**
	 * Returns the predicate interface with a given number of parameters, generating it if needed, in the default class
	 * loader of the class factory.
	 *
	 * @param <T> the type of the interface
	 * @param parametersLength the number of parameters
	 * @return the interface
	 */
	public <T> Class<T> loadOrBuildAndDefinePredicateSubType(int parametersLength);

	/**
	 * Returns the predicate interface with a given number of parameters, generating it if needed, in a class loader.
	 *
	 * @param <T> the type of the interface
	 * @param classLoader the class loader, or {@code null} for the default class loader of the class factory
	 * @param parametersLength the number of parameters
	 * @return the interface
	 */
	public <T> Class<T> loadOrBuildAndDefinePredicateSubType(ClassLoader classLoader, int parametersLength);


}
