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


import static org.burningwave.core.assembler.StaticComponentContainer.BufferHandler;
import static org.burningwave.core.assembler.StaticComponentContainer.ClassLoaders;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.Members;

import java.lang.reflect.Member;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.burningwave.core.Criteria;
import org.burningwave.core.function.PentaPredicate;

/**
 * A criteria that selects classes, used by the hunters through {@link SearchConfig#by(ClassCriteria)}. Its conditions
 * are combined as described in {@link Criteria}:
 * <pre>{@code
 * ClassCriteria criteria = ClassCriteria.create().className(
 *     name -> name.endsWith("Service")
 * ).and().byClassesThatMatch(
 *     (uploadedClasses, cls) -> uploadedClasses.get(Closeable.class).isAssignableFrom(cls)
 * ).useClasses(
 *     Closeable.class
 * );
 * }</pre>
 * The classes passed to {@link #useClasses(Class...)} are loaded through the class loader of the search, so that they
 * can be compared with the classes found even when an isolated class loader loads them.
 */
@SuppressWarnings("unchecked")
public class ClassCriteria extends CriteriaWithClassElementsSupplyingSupport<Class<?>, ClassCriteria, ClassCriteria.TestContext> {
	Map<String, MemberCriteria<?, ?, ?>> memberCriterias;
	PentaPredicate<ClassCriteria, TestContext, MemberCriteria<?, ?, ?>, String, Class<?>> membersPredicate;
	private boolean collectMembers;

	private ClassCriteria() {
		super();
		memberCriterias = new HashMap<>();
	}

	void init(ClassLoader classSupplier) {
		this.classSupplier = cls -> {
			try {
				return ClassLoaders.loadOrDefine(cls, classSupplier);
			} catch (ClassNotFoundException exc) {
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		};
		this.byteCodeSupplier = Classes::getByteCode;
		Collection<Class<?>> usedClasses = this.getClassesToBeUploaded() != null ?
			this.getClassesToBeUploaded() : new HashSet<>();
		for (MemberCriteria<?, ?, ?> memberCriteria : memberCriterias.values()) {
			memberCriteria.init(this.classSupplier, this.byteCodeSupplier);
			if (memberCriteria.getClassesToBeUploaded() != null) {
				usedClasses.addAll(memberCriteria.getClassesToBeUploaded());
			}
		}
		if (!usedClasses.isEmpty()) {
			for (MemberCriteria<?, ?, ?> memberCriteria : memberCriterias.values()) {
				memberCriteria.useClasses(usedClasses);
			}
			useClasses(usedClasses);
		}
		if (collectMembers) {
			membersPredicate = this::testAndCollectMembers;
		} else {
			membersPredicate = this::testMembers;
		}
	}

	/**
	 * Adds a condition that is true if the class, or one of its superclasses, matches a predicate that also receives
	 * the test context.
	 *
	 * @param predicate the predicate, which receives the test context and the class or one of its superclasses
	 * @return this criteria
	 */
	public ClassCriteria allThoseThatHaveAMatchInHierarchy(BiPredicate<TestContext, Class<?>> predicate) {
		return super.allThoseThatMatch((testContext, cls) -> {
            while (cls != null) {
                if (predicate.test(testContext, cls)) {
                    return true;
                }
                cls = cls.getSuperclass();
            }
            return false;
        });
	}

	/**
	 * Adds a condition that is true if the class, or one of its superclasses, matches a predicate.
	 *
	 * @param predicate the predicate, which receives the class or one of its superclasses
	 * @return this criteria
	 */
	public ClassCriteria allThoseThatHaveAMatchInHierarchy(Predicate<Class<?>> predicate) {
		return super.allThoseThatMatch((cls) -> {
            while (cls != null) {
                if (predicate.test(cls)) {
                    return true;
                }
                cls = cls.getSuperclass();
            }
            return false;
        });
	}

	/**
	 * Adds a condition that is true if the class, or one of its superclasses, matches a predicate that also receives
	 * the classes passed to {@link #useClasses(Class...)}.
	 *
	 * @param predicate the predicate, which receives a map from each class passed to {@link #useClasses(Class...)} to
	 * the same class loaded by the class loader of the search, and the class or one of its superclasses
	 * @return this criteria
	 */
	public ClassCriteria byClassesThatHaveAMatchInHierarchy(BiPredicate<Map<Class<?>, Class<?>>, Class<?>> predicate) {
		return byClassesThatMatch((uploadedClasses, cls) -> {
            while (cls != null) {
                if (predicate.test(uploadedClasses, cls)) {
                    return true;
                }
                cls = cls.getSuperclass();
            }
            return false;
        });
	}

	/**
	 * Adds a condition on the class that also receives the classes passed to {@link #useClasses(Class...)}.
	 *
	 * @param predicate the predicate, which receives a map from each class passed to {@link #useClasses(Class...)} to
	 * the same class loaded by the class loader of the search, and the class
	 * @return this criteria
	 */
	public ClassCriteria byClassesThatMatch(BiPredicate<Map<Class<?>, Class<?>>, Class<?>> predicate) {
		this.predicate = concat(
			this.predicate,
			(context, cls) -> {
				return predicate.test(context.getCriteria().getUploadedClasses(), cls);
			}
		);
		return this;
	}

	/**
	 * Creates a class criteria without conditions, which selects all the classes.
	 *
	 * @return the new class criteria
	 */
	public static ClassCriteria create() {
		return new ClassCriteria();
	}

	@Override
	protected ClassCriteria logicOperation(
		ClassCriteria leftCriteria, ClassCriteria rightCriteria,
		Function<BiPredicate<TestContext, Class<?>>, Function<BiPredicate<? super TestContext, ? super Class<?>>, BiPredicate<TestContext, Class<?>>>> binaryOperator,
		ClassCriteria targetCriteria
	) {
		leftCriteria.memberCriterias.entrySet().stream().collect(
			Collectors.toMap(
				Map.Entry::getKey, (entry) -> entry.getValue().createCopy(),
				(o1, o2) -> o1, () -> targetCriteria.memberCriterias
			)
		);
		rightCriteria.memberCriterias.entrySet().stream().collect(
			Collectors.toMap(
				Map.Entry::getKey, (entry) -> entry.getValue().createCopy(),
				(o1, o2) -> o1, () -> targetCriteria.memberCriterias
			)
		);
		targetCriteria.collectMembers = leftCriteria.collectMembers || rightCriteria.collectMembers;
		return super.logicOperation(leftCriteria, rightCriteria, binaryOperator, targetCriteria);
	}

	/**
	 * Adds a condition on the name of the package of the class.
	 *
	 * @param predicate the predicate, which receives the name of the package, or {@code null} if the class has no
	 * package
	 * @return this criteria
	 */
	public ClassCriteria packageName(final Predicate<String> predicate) {
		this.predicate = concat(
			this.predicate,
			(testContext, cls) -> {
				Package pckg = cls.getPackage();
				return pckg != null?
					predicate.test(pckg.getName()):
					predicate.test(null);
			}
		);
		return this;
	}


	/**
	 * Adds a condition on the name of the class.
	 *
	 * @param predicate the predicate, which receives the name of the class
	 * @return this criteria
	 */
	public ClassCriteria className(final Predicate<String> predicate) {
		this.predicate = concat(
			this.predicate,
			(testContext, cls) -> predicate.test(cls.getName())
		);
		return this;
	}


	/**
	 * Adds a condition on the byte code of the class.
	 *
	 * @param predicate the predicate, which receives the byte code of the class
	 * @return this criteria
	 */
	public ClassCriteria byBytecode(Predicate<byte[]> predicate) {
		this.predicate = concat(
			this.predicate,
			(context, cls) -> {
				ClassCriteria criteria = context.getCriteria();
				return predicate.test(BufferHandler.toByteArray(criteria.byteCodeSupplier.apply(cls)));
			}
		);
		return this;
	}

	/**
	 * Adds a condition on the byte code of the class that also receives the byte code of the classes passed to
	 * {@link #useClasses(Class...)}.
	 *
	 * @param predicate the predicate, which receives the byte code of each class passed to
	 * {@link #useClasses(Class...)} and the byte code of the class
	 * @return this criteria
	 */
	public ClassCriteria byBytecode(BiPredicate<Map<Class<?>, byte[]>, byte[]> predicate) {
		this.predicate = concat(
			this.predicate,
			(context, cls) -> {
				ClassCriteria criteria = context.getCriteria();
				return predicate.test(
					criteria.getLoadedBytecode(),
					BufferHandler.toByteArray(criteria.byteCodeSupplier.apply(cls))
				);
			}
		);
		return this;
	}

	/**
	 * Adds a condition that is true if the class has at least one member that matches a member criteria, such as a
	 * {@link MethodCriteria}. The members found are collected, and the {@link ClassHunter.SearchResult} of a search
	 * returns them.
	 *
	 * @param <M> not used
	 * @param memberCriteria the member criteria
	 * @return this criteria
	 */
	public <M extends Member> ClassCriteria byMembers(MemberCriteria<?, ?, ?> memberCriteria) {
		final String key = UUID.randomUUID().toString();
		this.memberCriterias.put(key, memberCriteria);
		this.predicate = concat(
			this.predicate,
			(context, cls) -> {
				ClassCriteria criteria = context.getCriteria();
				return criteria.membersPredicate.test(criteria, context, memberCriteria, key, cls);
			}
		);
		this.collectMembers = true;
		return this;
	}

	private boolean testMembers(
		ClassCriteria criteria,
		TestContext context,
		MemberCriteria<?, ?, ?> memberCriteria,
		String key,
		Class<?> cls
	) {
		return Members.match(criteria.memberCriterias.get(key), cls);
	}

	private boolean testAndCollectMembers(
		ClassCriteria criteria,
		TestContext context,
		MemberCriteria<?, ?, ?> memberCriteria,
		String key,
		Class<?> cls
	) {
		Collection<Member> members = (Collection<Member>)Members.findAll(criteria.memberCriterias.get(key), cls);
		context.addMembersFound(memberCriteria, members);
		return !members.isEmpty();
	}

	@Override
	public ClassCriteria createCopy() {
		ClassCriteria copy = super.createCopy();
		this.memberCriterias.entrySet().stream().collect(
			Collectors.toMap(
				Map.Entry::getKey, (entry) -> entry.getValue().createCopy(),
				(o1, o2) -> o1, () -> copy.memberCriterias
			)
		);
		copy.collectMembers = this.collectMembers;
		return copy;
	}


	@Override
	protected TestContext createTestContext() {
		return TestContext.create(this);
	}


	/**
	 * The context of a test of a class criteria, which also holds the members found through its member criteria.
	 */
	public static class TestContext extends Criteria.TestContext<Class<?>, ClassCriteria> {
		private enum Elements {
			MEMBERS_FOUND
		}

		/**
		 * Creates the test context of a class criteria.
		 *
		 * @param criteria the class criteria
		 */
		protected TestContext(ClassCriteria criteria) {
			super(criteria);
			if (criteria.collectMembers) {
				put(Elements.MEMBERS_FOUND, new ConcurrentHashMap<MemberCriteria<?, ?, ?>, Collection<Member>>());
			}
		}

		/**
		 * Creates the test context of a class criteria.
		 *
		 * @param criteria the class criteria
		 * @return the new test context
		 */
		public static TestContext create(ClassCriteria criteria) {
			return new TestContext(criteria);
		}

		/**
		 * Returns the members found through the member criteria of the class criteria, grouped by member criteria.
		 *
		 * @return the members found, or {@code null} if the class criteria has no member criteria
		 */
		public Map<MemberCriteria<?, ?, ?>, Collection<Member>> getMembersFound() {
			return get(Elements.MEMBERS_FOUND);
		}

		void addMembersFound(MemberCriteria<?, ?, ?> criteria, Collection<Member> members) {
			getMembersFound().put(criteria, members);
		}
	}


	/**
	 * Releases the resources of this criteria, its member criteria included.
	 */
	@Override
	public void close() {
		this.memberCriterias.clear();
		this.memberCriterias = null;
		this.membersPredicate = null;
		super.close();
	}
}
