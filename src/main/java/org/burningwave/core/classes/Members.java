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
import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.Members;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Array;
import java.lang.reflect.Executable;
import java.lang.reflect.Member;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.burningwave.core.function.TriFunction;

/**
 * Finds the members of a class, filtered through a {@link MemberCriteria}, in the class and, depending on the criteria,
 * in its interfaces and superclasses: the members declared by a class are retrieved through the JVM driver, so they
 * include the ones that the reflection API hides. It is also the base of the {@link Fields}, {@link Methods} and
 * {@link Constructors} components.
 * <p>
 * The component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#Members}.
 */
@SuppressWarnings("unchecked")
public class Members {

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Members}.
	 *
	 * @return the new component
	 */
	public static Members create() {
		return new Members();
	}

	/**
	 * Returns the only member that matches a criteria. If more than one member matches, this method throws an
	 * {@link Exception}, even though it does not declare it.
	 *
	 * @param <M> the type of the member
	 * @param criteria the member criteria
	 * @param classFrom the class where the search starts
	 * @return the member, or {@code null} if no member matches
	 */
	public <M extends Member> M findOne(MemberCriteria<M, ?, ?> criteria, Class<?> classFrom) {
		Collection<M> members = findAll(criteria, classFrom);
		if (members.size() > 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("More than one member found for class {}", classFrom.getName());
		}
		return members.stream().findFirst().orElse(null);
	}

	/**
	 * Returns all the members that match a criteria: first the ones of the class, then the ones of its interfaces and
	 * of its superclasses, up to the class where the criteria stops the scan. If the criteria has a result predicate
	 * that the members found do not pass, the result is empty.
	 *
	 * @param <M> the type of the members
	 * @param criteria the member criteria
	 * @param classFrom the class where the search starts
	 * @return the members found
	 */
	public <M extends Member> Collection<M> findAll(MemberCriteria<M, ?, ?> criteria, Class<?> classFrom) {
		Collection<M> result = findAll(
			classFrom,
			classFrom,
			criteria.getScanUpToPredicate(),
			criteria.getMembersSupplier(),
			criteria.getPredicateOrTruePredicateIfPredicateIsNull(),
			new HashSet<>(),
			new LinkedHashSet<>()
		);
		Predicate<Collection<M>> resultPredicate = criteria.getResultPredicate();
		return resultPredicate == null?
				result :
				resultPredicate.test(result)?
					result :
					new LinkedHashSet<>();
	}

	private <M extends Member> Collection<M> findAll(
		Class<?> initialClsFrom,
		Class<?> currentScannedClass,
		BiPredicate<Class<?>, Class<?>> clsPredicate,
		BiFunction<Class<?>, Class<?>, M[]> memberSupplier,
		Predicate<M> predicate,
		Set<Class<?>> visitedInterfaces,
		Collection<M> collection
	) {
		for (M member : memberSupplier.apply(initialClsFrom, currentScannedClass)) {
			if (predicate.test(member)) {
				collection.add(member);
			}
		}
		for (Class<?> interf : currentScannedClass.getInterfaces()) {
			if (!visitedInterfaces.add(interf)) {
				continue;
			}
			collection = findAll((Class<?>) initialClsFrom, interf, clsPredicate, memberSupplier, predicate, visitedInterfaces, collection);
			if (!(collection instanceof Set)) {
				return collection;
			}
			if (clsPredicate.test(initialClsFrom, currentScannedClass)) {
				return Collections.unmodifiableCollection(collection);
			}
		}
		Class<?> superClass = currentScannedClass.getSuperclass();
		if (!(collection instanceof Set) || ((superClass = currentScannedClass.getSuperclass()) == null && currentScannedClass.isInterface())) {
			return collection;
		}
		if (superClass == null || clsPredicate.test(initialClsFrom, currentScannedClass)) {
			return Collections.unmodifiableCollection(collection);
		}
		return findAll(
			initialClsFrom,
			superClass,
			clsPredicate,
			memberSupplier,
			predicate,
			visitedInterfaces,
			collection
		);
	}

	/**
	 * Tells whether at least one member matches a criteria.
	 *
	 * @param <M> the type of the members
	 * @param criteria the member criteria
	 * @param classFrom the class where the search starts
	 * @return {@code true} if a member matches
	 */
	public <M extends Member> boolean match(MemberCriteria<M, ?, ?> criteria, Class<?> classFrom) {
		return findFirst(criteria, classFrom) != null;
	}

	/**
	 * Returns the first member that matches a criteria, in the order of {@link #findAll(MemberCriteria, Class)}.
	 *
	 * @param <M> the type of the member
	 * @param criteria the member criteria
	 * @param classFrom the class where the search starts
	 * @return the member, or {@code null} if no member matches
	 */
	public <M extends Member> M findFirst(MemberCriteria<M, ?, ?> criteria, Class<?> classFrom) {
		Predicate<Collection<M>> resultPredicate = criteria.getResultPredicate();
		if (resultPredicate == null) {
			return findFirst(
				classFrom,
				classFrom,
				criteria.getScanUpToPredicate(),
				criteria.getMembersSupplier(),
				criteria.getPredicateOrTruePredicateIfPredicateIsNull(),
				new HashSet<>()
			);
		} else {
			Collection<M> result = findAll(
				classFrom,
				classFrom,
				criteria.getScanUpToPredicate(),
				criteria.getMembersSupplier(),
				criteria.getPredicateOrTruePredicateIfPredicateIsNull(),
				new HashSet<>(),
				new LinkedHashSet<>()
			);
			return resultPredicate.test(result) ?
				result.stream().findFirst().orElseGet(() -> null) :
				null;
		}
	}

	private <M extends Member> M findFirst(
		Class<?> initialClsFrom,
		Class<?> currentScannedClass,
		BiPredicate<Class<?>, Class<?>> clsPredicate,
		BiFunction<Class<?>, Class<?>, M[]>
		memberSupplier, Predicate<M> predicate,
		Set<Class<?>> visitedInterfaces
	) {
		for (M member : memberSupplier.apply(initialClsFrom, currentScannedClass)) {
			if (predicate.test(member)) {
				return member;
			}
		}
		for (Class<?> interf : currentScannedClass.getInterfaces()) {
			if (!visitedInterfaces.add(interf)) {
				continue;
			}
			M member = findFirst(initialClsFrom, interf, clsPredicate, memberSupplier, predicate, visitedInterfaces);
			if (member != null || clsPredicate.test(initialClsFrom, currentScannedClass)) {
				return member;
			}
		}
		return
			(clsPredicate.test(initialClsFrom, currentScannedClass) || currentScannedClass.getSuperclass() == null) ?
				null :
				findFirst(initialClsFrom, currentScannedClass.getSuperclass(), clsPredicate, memberSupplier, predicate, visitedInterfaces);
	}

	/**
	 * The base class of the components that handle a kind of members, such as {@link Fields}.
	 *
	 * @param <M> the type of the members
	 * @param <C> the type of the member criteria
	 */
	public static abstract class Handler<M extends Member, C extends MemberCriteria<M, C, ?>> {

		/**
		 * Returns the only member that matches a criteria: see {@link Members#findOne(MemberCriteria, Class)}.
		 *
		 * @param criteria the member criteria
		 * @param classFrom the class where the search starts
		 * @return the member, or {@code null} if no member matches
		 */
		public M findOne(C criteria, Class<?> classFrom) {
			return Members.findOne(criteria, classFrom);
		}

		/**
		 * Returns all the members that match a criteria: see {@link Members#findAll(MemberCriteria, Class)}.
		 *
		 * @param criteria the member criteria
		 * @param classFrom the class where the search starts
		 * @return the members found
		 */
		public Collection<M> findAll(C criteria, Class<?> classFrom) {
			return Members.findAll(criteria, classFrom);
		}

		/**
		 * Tells whether at least one member matches a criteria.
		 *
		 * @param criteria the member criteria
		 * @param classFrom the class where the search starts
		 * @return {@code true} if a member matches
		 */
		public boolean match(C criteria, Class<?> classFrom) {
			return Members.match(criteria, classFrom);
		}

		/**
		 * Returns the first member that matches a criteria: see {@link Members#findFirst(MemberCriteria, Class)}.
		 *
		 * @param criteria the member criteria
		 * @param classFrom the class where the search starts
		 * @return the member, or {@code null} if no member matches
		 */
		public M findFirst(C criteria, Class<?> classFrom) {
			return Members.findFirst(criteria, classFrom);
		}

		Collection<M> findAllAndApply(C criteria, Class<?> targetClass, Consumer<M>... consumers) {
			Collection<M> members = findAll(criteria, targetClass);
			Optional.ofNullable(consumers).ifPresent(cnsms ->
				members.stream().forEach(member ->
					Stream.of(cnsms).filter(consumer ->
						consumer != null
					).forEach(consumer -> {
						consumer.accept(member);
					})
				)
			);
			return members;
		}

		M findOneAndApply(C criteria, Class<?> targetClass, Consumer<M>... consumers) {
			M member = findOne(criteria, targetClass);
			Optional.ofNullable(consumers).ifPresent(cnsms ->
				Optional.ofNullable(member).ifPresent(mmb ->
					Stream.of(cnsms).filter(consumer ->
						consumer != null
					).forEach(consumer -> {
						consumer.accept(mmb);
					})
				)
			);
			return member;
		}

		/**
		 * Returns all the members that match a criteria, after making them accessible through the JVM driver.
		 *
		 * @param criteria the member criteria
		 * @param targetClass the class where the search starts
		 * @return the members found
		 */
		public Collection<M> findAllAndMakeThemAccessible(
			C criteria,
			Class<?> targetClass
		) {
			return findAllAndApply(
				criteria, targetClass, (member) -> {
					setAccessible(member, true);
				}
			);
		}

		/**
		 * Sets the accessible flag of a member through the JVM driver, which works also when the module system would
		 * not allow it.
		 *
		 * @param member the member
		 * @param flag the value of the flag
		 */
		public void setAccessible(M member, boolean flag) {
			Driver.setAccessible((AccessibleObject)member, flag);
		}

		String getCacheKey(Class<?> targetClass, String groupName, Class<?>... arguments) {
			if (arguments == null) {
				arguments = new Class<?>[] {null};
			}
			String argumentsKey = "";
			if (arguments != null && arguments.length > 0) {
				StringBuffer argumentsKeyStringBuffer = new StringBuffer();
				Stream.of(arguments).forEach(cls ->
					argumentsKeyStringBuffer.append("/" + Optional.ofNullable(cls).map(Class::getName).orElseGet(() ->"null"))
				);
				argumentsKey = argumentsKeyStringBuffer.toString();
			}
			String cacheKey = "/" + targetClass.getName() + "@" + targetClass.hashCode() +
				"/" + groupName +
				argumentsKey;
			return cacheKey;
		}

		/**
		 * The base class of the components that handle methods and constructors: it also finds their method handles and
		 * retrieves the callers of the current method from the stack trace.
		 *
		 * @param <E> the type of the executables
		 * @param <C> the type of the criteria
		 */
		public static abstract class OfExecutable<E extends Executable, C extends ExecutableMemberCriteria<E, C, ?>> extends Members.Handler<E, C> {
			private Collection<String> classNamesToIgnoreToDetectTheCallingMethod;

			/**
			 * Creates the handler.
			 */
			public OfExecutable() {
				classNamesToIgnoreToDetectTheCallingMethod = new HashSet<>();
				Class<?> cls = this.getClass();
				while (!cls.getName().equals(OfExecutable.class.getSuperclass().getName())) {
					classNamesToIgnoreToDetectTheCallingMethod.add(cls.getName());
					cls = cls.getSuperclass();
				}
			}

			Object[] getArgumentArray(
				E member,
				TriFunction<E, Supplier<List<Object>>, Object[], List<Object>> argumentListSupplier,
				Supplier<List<Object>> listSupplier,
				Object... arguments
			) {
				List<Object> argumentList = argumentListSupplier.apply(member, listSupplier, arguments);
				return argumentList.toArray(new Object[argumentList.size()]);
			}

			List<Object> getFlatArgumentList(E member, Supplier<List<Object>> argumentListSupplier, Object... arguments) {
				Parameter[] parameters = member.getParameters();
				List<Object> argumentList = argumentListSupplier.get();
				if (arguments != null) {
					if (parameters.length > 0 && parameters[parameters.length - 1].isVarArgs()) {
						for (int i = 0; i < arguments.length && i < parameters.length - 1; i++) {
							argumentList.add(arguments[i]);
						}
						if (arguments.length == parameters.length) {
							Parameter lastParameter = parameters[parameters.length -1];
							Object lastArgument = arguments[arguments.length -1];
							if (lastArgument != null &&
								lastArgument.getClass().isArray() &&
								lastArgument.getClass().equals(lastParameter.getType())) {
								for (int i = 0; i < Array.getLength(lastArgument); i++) {
									argumentList.add(Array.get(lastArgument, i));
								}
							} else {
								argumentList.add(lastArgument);
							}
						} else if (arguments.length > parameters.length) {
							for (int i = parameters.length - 1; i < arguments.length; i++) {
								argumentList.add(arguments[i]);
							}
						} else if (arguments.length < parameters.length) {
							argumentList.add(null);
						}
					} else if (arguments.length > 0) {
						for (Object argument : arguments) {
							argumentList.add(argument);
						}
					}
				} else {
					argumentList.add(null);
				}
				return argumentList;
			}

			List<Object> getArgumentListWithArrayForVarArgs(E member, Supplier<List<Object>> argumentListSupplier, Object... arguments) {
				Parameter[] parameters = member.getParameters();
				List<Object> argumentList = argumentListSupplier.get();
				if (arguments != null) {
					if (parameters.length > 0 && parameters[parameters.length - 1].isVarArgs()) {
						for (int i = 0; i < arguments.length && i < parameters.length - 1; i++) {
							argumentList.add(arguments[i]);
						}
						Parameter lastParameter = parameters[parameters.length -1];
						if (arguments.length == parameters.length) {
							Object lastArgument = arguments[arguments.length -1];
							if (lastArgument != null &&
								lastArgument.getClass().isArray() &&
								lastArgument.getClass().equals(lastParameter.getType())) {
								argumentList.add(lastArgument);
							} else {
								Object array = Array.newInstance(lastParameter.getType().getComponentType(), 1);
								Array.set(array, 0, lastArgument);
								argumentList.add(array);
							}
						} else if (arguments.length > parameters.length) {
							Object array = Array.newInstance(lastParameter.getType().getComponentType(), arguments.length - (parameters.length - 1));
							for (int i = parameters.length - 1, j = 0; i < arguments.length; i++, j++) {
								Array.set(array, j, arguments[i]);
							}
							argumentList.add(array);
						} else if (arguments.length < parameters.length) {
							argumentList.add(Array.newInstance(lastParameter.getType().getComponentType(),0));
						}
					} else if (arguments.length > 0) {
						for (Object argument : arguments) {
							argumentList.add(argument);
						}
					}
				} else {
					argumentList.add(null);
				}
				return argumentList;
			}

			static Class<?>[] retrieveParameterTypes(Executable member, List<Class<?>> argumentsClassesAsList) {
				Parameter[] memberParameter = member.getParameters();
				Class<?>[] memberParameterTypes = member.getParameterTypes();
				if (memberParameter.length > 0 && memberParameter[memberParameter.length - 1].isVarArgs()) {
					Class<?> varArgsType =
						argumentsClassesAsList.size() > 0 &&
						argumentsClassesAsList.get(argumentsClassesAsList.size()-1) != null &&
						argumentsClassesAsList.get(argumentsClassesAsList.size()-1).isArray()?
						memberParameter[memberParameter.length - 1].getType():
						memberParameter[memberParameter.length - 1].getType().getComponentType();
					if (memberParameter.length == 1) {
						memberParameterTypes = new Class<?>[argumentsClassesAsList.size()];
						for (int j = 0; j < memberParameterTypes.length; j++) {
							memberParameterTypes[j] = varArgsType;
						}
					} else if (memberParameter.length - 1 <= argumentsClassesAsList.size()) {
						memberParameterTypes = new Class<?>[argumentsClassesAsList.size()];
						for (int j = 0; j < memberParameterTypes.length; j++) {
							if (j < (memberParameter.length - 1)) {
								memberParameterTypes[j] = memberParameter[j].getType();
							} else {
								memberParameterTypes[j] = varArgsType;
							}
						}
					}
				}
				return memberParameterTypes;
			}


			Collection<E> searchForExactMatch(Collection<E> members, Class<?>... arguments) {
				List<Class<?>> argumentsClassesAsList = Arrays.asList(arguments);
				//Collection<E> membersThatMatch = new LinkedHashSet<>();
				Collection<E> membersThatMatch = new TreeSet<>(new Comparator<E>() {
					@Override
					public int compare(E executableOne, E executableTwo) {
						Parameter[] executableOneParameters = executableOne.getParameters();
						Parameter[] executableTwoParameters = executableTwo.getParameters();
						if (executableOneParameters.length == argumentsClassesAsList.size()) {
							if (executableTwoParameters.length == argumentsClassesAsList.size()) {
								if (executableOneParameters.length > 0 && executableOneParameters[executableOneParameters.length - 1].isVarArgs()) {
									if (executableTwoParameters.length > 0 && executableTwoParameters[executableTwoParameters.length - 1].isVarArgs()) {
										return 0;
									}
									return 1;
								} else if (executableTwoParameters.length > 0 && executableTwoParameters[executableTwoParameters.length - 1].isVarArgs()) {
									return -1;
								} else {
									return 0;
								}
							}
							return -1;
						} else if (executableTwoParameters.length == argumentsClassesAsList.size()) {
							return 1;
						}
						return 0;
					}

				});

				for (E executable : members) {
					Class<?>[] parameterTypes = retrieveParameterTypes(executable, argumentsClassesAsList);
					boolean exactMatch = true;
					for (int i = 0; i < parameterTypes.length; i++) {
						if (argumentsClassesAsList.get(i) != null &&
							!Classes.getClassOrWrapper(argumentsClassesAsList.get(i)).equals(Classes.getClassOrWrapper(parameterTypes[i]))
						) {
							exactMatch = false;
						}
					}
					if (exactMatch) {
						membersThatMatch.add(executable);
					}
				}
				return membersThatMatch;
			}

			/**
			 * Returns the stack trace element of the external caller of the method that calls this one, that is the
			 * first element of the stack trace, after the one of the calling method, that belongs to another source
			 * file.
			 *
			 * @return the stack trace element of the external caller
			 */
			public StackTraceElement retrieveExternalCallerInfo() {
				return retrieveExternalCallerInfo(Thread.currentThread().getStackTrace(), 1);
			}

			/**
			 * Returns the element of a stack trace that belongs to the external caller of the method that calls this
			 * one: see {@link #retrieveExternalCallerInfo()}.
			 *
			 * @param stackTrace the stack trace
			 * @return the stack trace element of the external caller
			 */
			public StackTraceElement retrieveExternalCallerInfo(StackTraceElement[] stackTrace) {
				return retrieveExternalCallerInfo(stackTrace, 1);
			}
			/**
			 * Returns the element of a stack trace that belongs to an external caller of the method that calls this
			 * one, at a given depth among the external callers.
			 *
			 * @param stackTrace the stack trace
			 * @param level the depth of the caller, starting from 1
			 * @return the stack trace element of the external caller
			 */
			public StackTraceElement retrieveExternalCallerInfo(StackTraceElement[] stackTrace, int level) {
				return retrieveExternalCallerInfo(stackTrace, (clientMethodSTE, currentIteratedSTE) ->
					!retrieveFileNameRelativePath(clientMethodSTE).equals(retrieveFileNameRelativePath(currentIteratedSTE)),
					level
				);
			}

			/**
			 * Returns the stack trace element of the first external caller of the method that calls this one, selected
			 * through a filter. The level is currently not used: the method always returns the first external caller.
			 *
			 * @param filter the filter, which receives the stack trace element of the calling method and an element of
			 * the stack trace, and tells whether the latter is an external caller
			 * @param level not used
			 * @return the stack trace element of the external caller
			 */
			public StackTraceElement retrieveExternalCallerInfo(BiPredicate<StackTraceElement, StackTraceElement> filter, int level) {
				return retrieveExternalCallerInfo(Thread.currentThread().getStackTrace(), filter, 1);
			}

			/**
			 * Returns the element of a stack trace that belongs to an external caller of the method that calls this
			 * one, selected through a filter, at a given depth.
			 *
			 * @param stackTrace the stack trace
			 * @param filter the filter, which receives the stack trace element of the calling method and an element of
			 * the stack trace, and tells whether the latter is an external caller
			 * @param level the depth of the caller, starting from 1
			 * @return the stack trace element of the external caller
			 */
			public StackTraceElement retrieveExternalCallerInfo(StackTraceElement[] stackTrace, BiPredicate<StackTraceElement, StackTraceElement> filter, int level) {
				return retrieveExternalCallersInfo(stackTrace, filter, level).get(level - 1);
			}

			/**
			 * Returns the stack trace elements of the external callers of the method that calls this one, up to a given
			 * depth.
			 *
			 * @param level the depth
			 * @return the stack trace elements of the external callers
			 */
			public List<StackTraceElement> retrieveExternalCallersInfo(int level) {
				return retrieveCallersInfo(Thread.currentThread().getStackTrace(), level);
			}

			/**
			 * Returns the stack trace elements of all the external callers of the method that calls this one.
			 *
			 * @return the stack trace elements of the external callers
			 */
			public List<StackTraceElement> retrieveExternalCallersInfo() {
				return retrieveCallersInfo(Thread.currentThread().getStackTrace(), -1);
			}

			/**
			 * Returns the elements of a stack trace that belong to the external callers of the method that calls this
			 * one, up to a given depth.
			 *
			 * @param stackTrace the stack trace
			 * @param level the depth, or a negative number for all the external callers
			 * @return the stack trace elements of the external callers
			 */
			public List<StackTraceElement> retrieveCallersInfo(StackTraceElement[] stackTrace, int level) {
				return retrieveExternalCallersInfo(stackTrace, (clientMethodSTE, currentIteratedSTE) ->
					!retrieveFileNameRelativePath(clientMethodSTE).equals(retrieveFileNameRelativePath(currentIteratedSTE)),
					level
				);
			}

			private String retrieveFileNameRelativePath(StackTraceElement stackTraceElement) {
				return Optional.ofNullable(
					Classes.retrievePackageName(stackTraceElement.getClassName()).replace(".", "/")
				).orElseGet(() -> "") + stackTraceElement.getFileName();
			}

			/**
			 * Returns the elements of a stack trace that belong to the external callers of the method that calls this
			 * one, selected through a filter, up to a given depth.
			 *
			 * @param stackTrace the stack trace
			 * @param filter the filter, which receives the stack trace element of the calling method and an element of
			 * the stack trace, and tells whether the latter is an external caller
			 * @param level the depth, or a negative number for all the external callers
			 * @return the stack trace elements of the external callers
			 */
			public List<StackTraceElement> retrieveExternalCallersInfo(StackTraceElement[] stackTrace, BiPredicate<StackTraceElement, StackTraceElement> filter, int level) {
				List<StackTraceElement> clientMethodCallersSTE = new ArrayList<>();
				if (level == 0) {
					return clientMethodCallersSTE;
				}
				StackTraceElement clientMethodSTE = null;
				StackTraceElement clientMethodCallerSTE = null;
				int reachedLevel = 0;
				for (int i = 1; i < stackTrace.length; i ++) {
					if (clientMethodSTE == null && !classNamesToIgnoreToDetectTheCallingMethod.contains(stackTrace[i].getClassName())) {
						clientMethodSTE = stackTrace[i];
						continue;
					}
					if (clientMethodSTE != null && filter.test(clientMethodSTE, stackTrace[i])) {
						clientMethodCallerSTE = stackTrace[i];
					}
					if (clientMethodCallerSTE != null) {
						clientMethodCallersSTE.add(stackTrace[i]);
						if (++reachedLevel == level) {
							break;
						}
					}
				}
				return clientMethodCallersSTE;
			}

			/**
			 * Returns a method handle for a method or a constructor, found through a lookup with full access to its
			 * class, so that it can be invoked even if it is not accessible. The method handles are cached.
			 *
			 * @param executable the method or the constructor
			 * @return the method handle
			 */
			public MethodHandle findDirectHandle(E executable) {
				return findDirectHandleBox(executable).getHandler();
			}

			Members.Handler.OfExecutable.Box<E> findDirectHandleBox(E executable) {
				Class<?> targetClass = executable.getDeclaringClass();
				ClassLoader targetClassClassLoader = Classes.getClassLoader(targetClass);
				String cacheKey = getCacheKey(targetClass, "equals " + retrieveNameForCaching(executable), executable.getParameterTypes());
				return findDirectHandleBox(executable, targetClassClassLoader, cacheKey);
			}

			Members.Handler.OfExecutable.Box<E> findDirectHandleBox(E executable, ClassLoader classLoader, String cacheKey) {
				return (Box<E>)Cache.uniqueKeyForExecutableAndMethodHandle.getOrUploadIfAbsent(classLoader, cacheKey, () -> {
					try {
						Class<?> methodDeclaringClass = executable.getDeclaringClass();
						MethodHandles.Lookup consulter = Driver.getConsulter(methodDeclaringClass);
						return new Members.Handler.OfExecutable.Box<>(consulter,
							executable,
							retrieveMethodHandle(consulter, executable)
						);
					} catch (NoSuchMethodException | IllegalAccessException exc) {
						return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
					}
				});
			}

			/**
			 * Returns the method handles of all the members that match a criteria.
			 *
			 * @param criteria the criteria
			 * @param clsFrom the class where the search starts
			 * @return the method handles
			 */
			public Collection<MethodHandle> findAllDirectHandle(C criteria, Class<?> clsFrom) {
				return findAll(
					criteria, clsFrom
				).stream().map(this::findDirectHandle).collect(Collectors.toSet());
			}

			/**
			 * Returns the method handle of the first member that matches a criteria.
			 *
			 * @param criteria the criteria
			 * @param clsFrom the class where the search starts
			 * @return the method handle, or {@code null} if no member matches
			 */
			public MethodHandle findFirstDirectHandle(C criteria, Class<?> clsFrom) {
				return Optional.ofNullable(findFirst(criteria, clsFrom)).map(this::findDirectHandle).orElseGet(() -> null);
			}

			/**
			 * Returns the method handle of the only member that matches a criteria: if more than one member matches,
			 * this method throws an {@link Exception}, even though it does not declare it.
			 *
			 * @param criteria the criteria
			 * @param clsFrom the class where the search starts
			 * @return the method handle, or {@code null} if no member matches
			 */
			public MethodHandle findOneDirectHandle(C criteria, Class<?> clsFrom) {
				return Optional.ofNullable(findOne(criteria, clsFrom)).map(this::findDirectHandle).orElseGet(() -> null);
			}

			abstract String retrieveNameForCaching(E executable);

			abstract MethodHandle retrieveMethodHandle(MethodHandles.Lookup consulter, E executable) throws NoSuchMethodException, IllegalAccessException;

			/**
			 * A method or a constructor together with its method handle and with the lookup that found it.
			 *
			 * @param <E> the type of the executable
			 */
			public static class Box<E extends Executable> {
				MethodHandles.Lookup consulter;
				E executable;
				MethodHandle handler;

				Box(MethodHandles.Lookup consulter, E executable, MethodHandle handler) {
					super();
					this.consulter = consulter;
					this.executable = executable;
					this.handler = handler;
				}

				/**
				 * Returns the lookup that found the method handle.
				 *
				 * @return the lookup
				 */
				public MethodHandles.Lookup getConsulter() {
					return consulter;
				}

				/**
				 * Returns the method or the constructor.
				 *
				 * @return the method or the constructor
				 */
				public E getExecutable() {
					return executable;
				}

				/**
				 * Returns the method handle.
				 *
				 * @return the method handle
				 */
				public MethodHandle getHandler() {
					return handler;
				}

			}
		}
	}

}
