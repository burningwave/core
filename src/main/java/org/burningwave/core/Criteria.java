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


import static org.burningwave.core.assembler.StaticComponentContainer.Constructors;

import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

import org.burningwave.core.function.Executor;
import org.burningwave.core.function.TriPredicate;

/**
 * A criteria made of conditions on elements, such as classes, members or the entries of zip archives: the test methods
 * apply the conditions to an element and return a {@link TestContext} that holds the result.
 * <p>
 * The first condition added becomes the predicate of the criteria; each following condition must be preceded by a call
 * to {@link #and()} or {@link #or()}, which sets how it combines with the previous ones, otherwise the method that adds
 * it throws an {@link Exception}, even though it does not declare it. The conditions are combined from left to right,
 * without precedence between the two operators:
 * <pre>{@code
 * ClassCriteria criteria = ClassCriteria.create()
 *     .className(name -> name.startsWith("org.example."))
 *     .and().allThoseThatMatch(cls -> !cls.isInterface());
 * }</pre>
 * {@link #and(Criteria)} and {@link #or(Criteria)} combine two criteria into a new one.
 *
 * @param <E> the type of the elements tested
 * @param <C> the type of the criteria
 * @param <T> the type of the test context
 */
@SuppressWarnings("unchecked")
public class Criteria<E, C extends Criteria<E, C, T>, T extends Criteria.TestContext<E, C>> implements Closeable {
	/**
	 * The conditions added so far, combined in a single predicate, or {@code null} if no condition has been added.
	 */
	protected BiPredicate<T, E> predicate;
	/**
	 * The logical operator set by {@link #and()} or {@link #or()}, which combines the next condition with the previous
	 * ones, or {@code null} if none is pending.
	 */
	protected Function<BiPredicate<T, E>, BiPredicate<T, E>> logicalOperator;

	/**
	 * Creates a criteria with a condition that also receives the test context.
	 *
	 * @param <E> the type of the elements tested
	 * @param <C> the type of the criteria
	 * @param <T> the type of the test context
	 * @param predicate the condition
	 * @return the new criteria
	 */
	@SuppressWarnings("resource")
	public final static <E, C extends Criteria<E, C, T>, T extends Criteria.TestContext<E, C>> Criteria<E, C, T> of(final BiPredicate<T, E> predicate) {
		return new Criteria<E, C, T>().allThoseThatMatch(predicate);
	}

	/**
	 * Creates a criteria with a condition.
	 *
	 * @param <E> the type of the elements tested
	 * @param <C> the type of the criteria
	 * @param <T> the type of the test context
	 * @param predicate the condition
	 * @return the new criteria
	 */
	@SuppressWarnings("resource")
	public final static <E, C extends Criteria<E, C, T>, T extends Criteria.TestContext<E, C>> Criteria<E, C, T> of(final Predicate<E> predicate) {
		return new Criteria<E, C, T>().allThoseThatMatch(predicate);
	}

	/**
	 * Makes the next condition combine with the previous ones through a logical AND.
	 *
	 * @return this criteria
	 */
	public C and(){
		logicalOperator = (predicate) -> this.predicate.and(predicate);
		return (C)this;
	}

	/**
	 * Makes the next condition combine with the previous ones through a logical OR.
	 *
	 * @return this criteria
	 */
	public C or(){
		logicalOperator = (predicate) -> this.predicate.or(predicate);
		return (C)this;
	}

	/**
	 * Creates a criteria that matches the elements matched by both this criteria and another one. Neither criteria
	 * changes.
	 *
	 * @param criteria the other criteria
	 * @return the new criteria
	 */
	public C and(C criteria) {
		return logicOperation(this.createCopy(), criteria.createCopy(), (predicate) -> predicate::and, newInstance());
	}

	/**
	 * Creates a criteria that matches the elements matched by this criteria or by another one. Neither criteria
	 * changes.
	 *
	 * @param criteria the other criteria
	 * @return the new criteria
	 */
	public C or(C criteria) {
		return logicOperation(this.createCopy(), criteria.createCopy(), (predicate) -> predicate::or, newInstance());
	}

	/**
	 * Negates the conditions added so far.
	 *
	 * @return this criteria
	 */
	public C negate() {
		predicate = predicate.negate();
		return (C)this;
	}

	/**
	 * Combines the conditions of two criteria into a target criteria through a logical operator: the subclasses
	 * override it to combine their own state too.
	 *
	 * @param leftCriteria the left operand
	 * @param rightCriteria the right operand
	 * @param binaryOperator the function that combines two predicates
	 * @param targetCriteria the criteria that receives the result
	 * @return the target criteria
	 */
	protected C logicOperation(C leftCriteria, C rightCriteria,
		Function<BiPredicate<T, E>, Function<BiPredicate<? super T, ? super E>, BiPredicate<T, E>>> binaryOperator,
		C targetCriteria
	) {
		targetCriteria.predicate =
			leftCriteria.predicate != null?
				(rightCriteria.predicate != null?
					binaryOperator.apply(leftCriteria.predicate).apply(rightCriteria.predicate) :
					leftCriteria.predicate):
				rightCriteria.predicate;
		return targetCriteria;
	}

	/**
	 * Adds a condition.
	 *
	 * @param predicate the condition
	 * @return this criteria
	 */
	public C allThoseThatMatch(final Predicate<E> predicate) {
		return allThoseThatMatch((context, entity) -> predicate.test(entity)) ;
	}


	/**
	 * Adds a condition that also receives the test context.
	 *
	 * @param predicate the condition, which receives the test context and the element
	 * @return this criteria
	 */
	public C allThoseThatMatch(final BiPredicate<T, E> predicate) {
		this.predicate = concat(
			this.predicate,
			(context, entity) -> predicate.test(context, entity)
		);
		return (C)this;
	}


	/**
	 * Creates a new criteria of the same class as this one, without conditions, through its constructor without
	 * parameters, even if it is not accessible.
	 *
	 * @return the new criteria
	 */
	protected C newInstance() {
		return Executor.get(() -> {
			return (C)Constructors.newInstanceDirectOf(this.getClass());
		});
	}

	BiPredicate<T, E> getPredicateWrapper(
		BiPredicate<T, E> function
	) {
		return Optional.ofNullable(function).map(innPredWrap ->
			(BiPredicate<T, E>) (criteria, entity) -> innPredWrap.test(criteria, entity)
		).orElse(null);
	}

	/**
	 * Returns a predicate that tests one by one the values extracted from an element, and is true as soon as one of
	 * them matches.
	 *
	 * @param <V> the type of the values
	 * @param valueSupplier the function that extracts the values from an element
	 * @param predicate the predicate, which receives the test context, the values and the index of the value to test
	 * @return the predicate
	 */
	protected <V> BiPredicate<T, E> getPredicateWrapper(
		final BiFunction<T, E, V[]> valueSupplier,
		final TriPredicate<T, V[], Integer> predicate
	) {
		return getPredicateWrapper((criteria, entity) -> {
			V[] array = valueSupplier.apply(criteria, entity);
			boolean result = false;
			for (int i = 0; i < array.length; i++) {
				if (result = predicate.test(criteria, array, i)) {
					break;
				}
			}
			//logDebug("test for {} return {}", entity, result);
			return result;
		});
	}

	/**
	 * Combines a predicate with another one through the logical operator set by {@link #and()} or {@link #or()}, which
	 * is then reset.
	 *
	 * @param mainPredicate the predicate of this criteria
	 * @param otherPredicate the predicate to add
	 * @return the combined predicate
	 */
	protected BiPredicate<T, E> concat(
		BiPredicate<T, E> mainPredicate,
		BiPredicate<T, E> otherPredicate
	) {
		BiPredicate<T, E> predicate = concat(mainPredicate, this.logicalOperator, otherPredicate);
		this.logicalOperator = null;
		return predicate;
	}

	/**
	 * Combines a predicate with another one through a logical operator: if one of them is {@code null}, it returns the
	 * other one, while if the operator is {@code null}, it throws an {@link Exception}, even though it does not declare
	 * it.
	 *
	 * @param <E> the type of the elements tested
	 * @param <C> the type of the criteria
	 * @param <T> the type of the test context
	 * @param mainPredicate the first predicate
	 * @param logicalOperator the function that combines the second predicate with the first one
	 * @param otherPredicate the second predicate
	 * @return the combined predicate
	 */
	@SuppressWarnings("hiding")
	protected <E, C extends Criteria<E, C, T>, T extends Criteria.TestContext<E, C>> BiPredicate<T, E> concat(
		BiPredicate<T, E> mainPredicate,
		Function<BiPredicate<T, E>, BiPredicate<T, E>> logicalOperator,
		BiPredicate<T, E> otherPredicate
	) {
		return Optional.ofNullable(otherPredicate).map(othPred ->
			Optional.ofNullable(mainPredicate).map(mainPred ->
				consumeLogicalOperator(othPred, logicalOperator)
			).orElse(othPred)
		).orElse(mainPredicate);
	}


	@SuppressWarnings("hiding")
	<E, C extends Criteria<E, C, T>, T extends Criteria.TestContext<E, C>> BiPredicate<T,E> consumeLogicalOperator(
		BiPredicate<T, E> input,
		Function<BiPredicate<T, E>,
		BiPredicate<T, E>> logicalOperator
	) {
		return Optional.ofNullable(logicalOperator).map(logOp -> {
			return logicalOperator.apply(input);
		}).orElseGet(() ->
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(
				"A call to and/or method is necessary before calling {} at {}",
				Thread.currentThread().getStackTrace()[10].getMethodName(),
				Thread.currentThread().getStackTrace()[11]
			)
		);
	}

	/**
	 * Tells whether this criteria has no conditions.
	 *
	 * @return {@code true} if no condition has been added
	 */
	public boolean hasNoPredicate() {
		return this.predicate == null;
	}

	/**
	 * Tests an element: the result is {@code false} if the element is {@code null}, and {@code true} if this criteria
	 * has no conditions.
	 *
	 * @param entity the element to test
	 * @return the test context, whose {@link TestContext#getResult()} is the result
	 */
	public T testWithFalseResultForNullEntityOrTrueResultForNullPredicate(E entity) {
		T context = createTestContext();
		testWithFalseResultForNullEntityOrTrueResultForNullPredicate(context, entity);
		return context;
	}

	/**
	 * Tests an element: the result is {@code true} if the element is {@code null} or if this criteria has no
	 * conditions.
	 *
	 * @param entity the element to test
	 * @return the test context, whose {@link TestContext#getResult()} is the result
	 */
	public T testWithTrueResultForNullEntityOrTrueResultForNullPredicate(E entity) {
		T context = createTestContext();
		testWithTrueResultForNullEntityOrTrueResultForNullPredicate(context, entity);
		return context;
	}

	/**
	 * Tests an element: the result is {@code false} if the element is {@code null} or if this criteria has no
	 * conditions.
	 *
	 * @param entity the element to test
	 * @return the test context, whose {@link TestContext#getResult()} is the result
	 */
	public T testWithFalseResultForNullEntityOrFalseResultForNullPredicate(E entity) {
		T context = createTestContext();
		testWithFalseResultForNullEntityOrFalseResultForNullPredicate(context, entity);
		return context;
	}

	/**
	 * Tests an element: the result is {@code true} if the element is {@code null}, and {@code false} if this criteria
	 * has no conditions.
	 *
	 * @param entity the element to test
	 * @return the test context, whose {@link TestContext#getResult()} is the result
	 */
	public T testWithTrueResultForNullEntityOrFalseResultForNullPredicate(E entity) {
		T context = createTestContext();
		testWithTrueResultForNullEntityOrFalseResultForNullPredicate(context, entity);
		return context;
	}

	/**
	 * Returns the conditions of this criteria as a predicate, which is {@code false} for every element if there are no
	 * conditions.
	 *
	 * @return the predicate
	 */
	public Predicate<E> getPredicateOrFalsePredicateIfPredicateIsNull() {
		return getPredicate(createTestContext(), false);
	}

	/**
	 * Returns the conditions of this criteria as a predicate, which is {@code true} for every element if there are no
	 * conditions.
	 *
	 * @return the predicate
	 */
	public Predicate<E> getPredicateOrTruePredicateIfPredicateIsNull() {
		return getPredicate(createTestContext(), true);
	}

	/**
	 * Returns a new test context whose predicate holds the conditions of this criteria, or is {@code false} for every
	 * element if there are no conditions.
	 *
	 * @return the new test context
	 */
	protected T getContextWithFalsePredicateForNullPredicate() {
		T context = createTestContext();
		getPredicate(context, false);
		return context;
	}

	/**
	 * Returns a new test context whose predicate holds the conditions of this criteria, or is {@code true} for every
	 * element if there are no conditions.
	 *
	 * @return the new test context
	 */
	protected T getContextWithTruePredicateForNullPredicate() {
		T context = createTestContext();
		getPredicate(context, true);
		return context;
	}

	private boolean testWithFalseResultForNullEntityOrTrueResultForNullPredicate(T context, E entity) {
		return Optional.ofNullable(entity).map(ent -> getPredicate(context, true).test(ent)).orElseGet(() ->
			context.setEntity(entity).setResult(false).getResult()
		);
	}

	private boolean testWithTrueResultForNullEntityOrTrueResultForNullPredicate(T context, E entity) {
		return Optional.ofNullable(entity).map(ent -> getPredicate(context, true).test(ent)).orElseGet(() ->
			context.setEntity(entity).setResult(true).getResult()
		);
	}

	private boolean testWithFalseResultForNullEntityOrFalseResultForNullPredicate(T context, E entity) {
		return Optional.ofNullable(entity).map(ent -> getPredicate(context, false).test(ent)).orElseGet(() ->
			context.setEntity(entity).setResult(false).getResult()
		);
	}

	private boolean testWithTrueResultForNullEntityOrFalseResultForNullPredicate(T context, E entity) {
		return Optional.ofNullable(entity).map(ent -> getPredicate(context, false).test(ent)).orElseGet(() ->
			context.setEntity(entity).setResult(true).getResult()
		);
	}

	private Predicate<E> getPredicate(T context, boolean defaultResult) {
		return context.setPredicate(
			this.predicate != null?
				(entity) -> {
				return context.setEntity(entity).setResult(this.predicate.test(
					context,
					entity
				)).getResult();
			} :
			(entity) -> {
				return context.setEntity(entity).setResult(defaultResult).getResult();
			}
		).getPredicate();
	}


	/**
	 * Creates a copy of this criteria, with the same conditions.
	 *
	 * @return the copy
	 */
	public C createCopy() {
		C copy = newInstance();
		copy.predicate = this.predicate;
		copy.logicalOperator = this.logicalOperator;
		return copy;
	}


	/**
	 * Creates the context of a test: the subclasses override it to return their own type of context.
	 *
	 * @return the new test context
	 */
	protected T createTestContext() {
		return (T)TestContext.<E, C, T>create((C)this);
	}


	/**
	 * The context of a test of a criteria: it holds the criteria, the element tested, the predicate and the result.
	 *
	 * @param <E> the type of the elements tested
	 * @param <C> the type of the criteria
	 */
	public static class TestContext<E, C extends Criteria<E, C, ?>> extends Context {
		private enum Elements {
			ENTITY,
			PREDICATE,
			TEST_RESULT,
			THIS_CRITERIA
		}

		/**
		 * Creates the context of a test of a criteria.
		 *
		 * @param criteria the criteria
		 */
		protected TestContext(C criteria) {
			super();
			put(Elements.THIS_CRITERIA, criteria);
		}

		/**
		 * Creates the context of a test of a criteria.
		 *
		 * @param <E> the type of the elements tested
		 * @param <C> the type of the criteria
		 * @param <T> the type of the test context
		 * @param criteria the criteria
		 * @return the new test context
		 */
		public static <E, C extends Criteria<E, C, T>, T extends Criteria.TestContext<E, C>> TestContext<E, C> create(C criteria) {
			return new TestContext<>(criteria);
		}

		/**
		 * Returns the criteria tested.
		 *
		 * @return the criteria
		 */
		public C getCriteria() {
			return get(Elements.THIS_CRITERIA);
		}

		<T extends Criteria.TestContext<E, C>> T setEntity(E entity) {
			put(Elements.ENTITY, entity);
			return (T) this;
		}

		/**
		 * Returns the element tested.
		 *
		 * @return the element
		 */
		public E getEntity() {
			return get(Elements.ENTITY);
		}

		<T extends Criteria.TestContext<E, C>> T setResult(Boolean result) {
			put(Elements.TEST_RESULT, result);
			return (T) this;
		}

		/**
		 * Returns the predicate that applies the conditions of the criteria.
		 *
		 * @return the predicate
		 */
		public Predicate<E> getPredicate() {
			return get(Elements.PREDICATE);
		}

		<T extends Criteria.TestContext<E, C>> T setPredicate(Predicate<E> predicate) {
			put(Elements.PREDICATE, predicate);
			return (T)this;
		}

		/**
		 * Returns the result of the test.
		 *
		 * @return the result, or {@code null} if the element has not been tested yet
		 */
		public Boolean getResult() {
			return super.get(Elements.TEST_RESULT);
		}
	}


	/**
	 * Releases the conditions of this criteria.
	 */
	@Override
	public void close() {
		this.predicate = null;
		this.logicalOperator = null;
	}


	/**
	 * A criteria whose conditions are plain predicates on the elements, without test context, such as
	 * {@link org.burningwave.core.io.FileSystemItem.Criteria}. The conditions are combined as in {@link Criteria}.
	 *
	 * @param <E> the type of the elements tested
	 * @param <C> the type of the criteria
	 */
	public static class Simple<E, C extends Simple<E, C>> implements Closeable {
		/**
		 * The conditions added so far, combined in a single predicate, or {@code null} if no condition has been added.
		 */
		protected Predicate<E> predicate;
		/**
		 * The logical operator set by {@link #and()} or {@link #or()}, which combines the next condition with the
		 * previous ones, or {@code null} if none is pending.
		 */
		protected Function<Predicate<E>, Predicate<E>> logicalOperator;

		/**
		 * Makes the next condition combine with the previous ones through a logical AND.
		 *
		 * @return this criteria
		 */
		public C and(){
			logicalOperator = (predicate) -> this.predicate.and(predicate);
			return (C)this;
		}

		/**
		 * Makes the next condition combine with the previous ones through a logical OR.
		 *
		 * @return this criteria
		 */
		public C or(){
			logicalOperator = (predicate) -> this.predicate.or(predicate);
			return (C)this;
		}

		/**
		 * Creates a criteria that matches the elements matched by both this criteria and another one. Neither criteria
		 * changes.
		 *
		 * @param criteria the other criteria
		 * @return the new criteria
		 */
		public C and(C criteria) {
			return logicOperation(this.createCopy(), criteria.createCopy(), (predicate) -> predicate::and, newInstance());
		}

		/**
		 * Creates a criteria that matches the elements matched by this criteria or by another one. Neither criteria
		 * changes.
		 *
		 * @param criteria the other criteria
		 * @return the new criteria
		 */
		public C or(C criteria) {
			return logicOperation(this.createCopy(), criteria.createCopy(), (predicate) -> predicate::or, newInstance());
		}

		/**
		 * Negates the conditions added so far.
		 *
		 * @return this criteria
		 */
		public C negate() {
			predicate = predicate.negate();
			return (C)this;
		}

		/**
		 * Combines the conditions of two criteria into a target criteria through a logical operator: the subclasses
		 * override it to combine their own state too.
		 *
		 * @param leftCriteria the left operand
		 * @param rightCriteria the right operand
		 * @param binaryOperator the function that combines two predicates
		 * @param targetCriteria the criteria that receives the result
		 * @return the target criteria
		 */
		protected C logicOperation(C leftCriteria, C rightCriteria,
			Function<Predicate<E>, Function<Predicate< ? super E>, Predicate<E>>> binaryOperator,
			C targetCriteria
		) {
			targetCriteria.predicate =
				leftCriteria.predicate != null?
					(rightCriteria.predicate != null?
						binaryOperator.apply(leftCriteria.predicate).apply(rightCriteria.predicate) :
						leftCriteria.predicate):
					rightCriteria.predicate;
			return targetCriteria;
		}


		/**
		 * Adds a condition.
		 *
		 * @param predicate the condition
		 * @return this criteria
		 */
		public C allThoseThatMatch(final Predicate<E> predicate) {
			this.predicate = concat(
				this.predicate,
				(entity) -> predicate.test(entity)
			);
			return (C)this;
		}

		Predicate<E> getPredicateWrapper(
			Predicate<E> function
		) {
			return Optional.ofNullable(function).map(innPredWrap ->
				(Predicate<E>) (entity) -> innPredWrap.test(entity)
			).orElse(null);
		}

		/**
		 * Returns a predicate that tests one by one the values extracted from an element, and is true as soon as one of
		 * them matches.
		 *
		 * @param <V> the type of the values
		 * @param valueSupplier the function that extracts the values from an element
		 * @param predicate the predicate, which receives the values and the index of the value to test
		 * @return the predicate
		 */
		protected <V> Predicate<E> getPredicateWrapper(
			final Function<E, V[]> valueSupplier,
			final BiPredicate<V[], Integer> predicate
		) {
			return getPredicateWrapper((entity) -> {
				V[] array = valueSupplier.apply(entity);
				boolean result = false;
				for (int i = 0; i < array.length; i++) {
					if (result = predicate.test(array, i)) {
						break;
					}
				}
				//logDebug("test for {} return {}", entity, result);
				return result;
			});
		}

		/**
		 * Combines a predicate with another one through the logical operator set by {@link #and()} or {@link #or()},
		 * which is then reset.
		 *
		 * @param mainPredicate the predicate of this criteria
		 * @param otherPredicate the predicate to add
		 * @return the combined predicate
		 */
		protected Predicate<E> concat(
			Predicate<E> mainPredicate,
			Predicate<E> otherPredicate
		) {
			Predicate<E> predicate = concat(mainPredicate, this.logicalOperator, otherPredicate);
			this.logicalOperator = null;
			return predicate;
		}

		/**
		 * Combines a predicate with another one through a logical operator: if one of them is {@code null}, it returns
		 * the other one, while if the operator is {@code null}, it throws an {@link Exception}, even though it does not
		 * declare it.
		 *
		 * @param <E> the type of the elements tested
		 * @param <C> the type of the criteria
		 * @param mainPredicate the first predicate
		 * @param logicalOperator the function that combines the second predicate with the first one
		 * @param otherPredicate the second predicate
		 * @return the combined predicate
		 */
		@SuppressWarnings("hiding")
		protected <E, C extends Simple<E, C>> Predicate<E> concat(
			Predicate<E> mainPredicate,
			Function<Predicate<E>, Predicate<E>> logicalOperator,
			Predicate<E> otherPredicate
		) {
			return Optional.ofNullable(otherPredicate).map(othPred ->
				Optional.ofNullable(mainPredicate).map(mainPred ->
					consumeLogicalOperator(othPred, logicalOperator)
				).orElse(othPred)
			).orElse(mainPredicate);
		}


		@SuppressWarnings("hiding")
		<E, C extends Simple<E, C>> Predicate<E> consumeLogicalOperator (
			Predicate<E> input,
			Function<Predicate<E>,
			Predicate<E>> logicalOperator
		) {
			return Optional.ofNullable(logicalOperator).map(logOp -> {
				return logicalOperator.apply(input);
			}).orElseGet(() ->
				org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(
					"A call to and/or method is necessary before calling {} at {}",
					Thread.currentThread().getStackTrace()[10].getMethodName(),
					Thread.currentThread().getStackTrace()[11]
				)
			);
		}

		/**
		 * Returns the conditions of this criteria as a predicate, which is {@code false} for every element if there are
		 * no conditions.
		 *
		 * @return the predicate
		 */
		public Predicate<E> getPredicateOrFalsePredicateIfPredicateIsNull() {
			return getPredicate(false);
		}

		/**
		 * Returns the conditions of this criteria as a predicate, which is {@code true} for every element if there are
		 * no conditions.
		 *
		 * @return the predicate
		 */
		public Predicate<E> getPredicateOrTruePredicateIfPredicateIsNull() {
			return getPredicate(true);
		}

		/**
		 * Tests an element: the result is {@code false} if this criteria has no conditions.
		 *
		 * @param entity the element to test
		 * @return the result
		 */
		public boolean testWithFalseResultForNullPredicate(E entity) {
			return getPredicateOrFalsePredicateIfPredicateIsNull().test(entity);
		}

		/**
		 * Tests an element: the result is {@code true} if this criteria has no conditions.
		 *
		 * @param entity the element to test
		 * @return the result
		 */
		public boolean testWithTrueResultForNullPredicate(E entity) {
			return getPredicateOrTruePredicateIfPredicateIsNull().test(entity);
		}

		/**
		 * Tests an element: the result is {@code false} if the element is {@code null}, and {@code true} if this
		 * criteria has no conditions.
		 *
		 * @param entity the element to test
		 * @return the result
		 */
		public boolean testWithFalseResultForNullEntityOrTrueResultForNullPredicate(E entity) {
			return Optional.ofNullable(entity).map(ent -> getPredicateOrTruePredicateIfPredicateIsNull().test(ent)).orElseGet(() ->
				false
			);
		}

		/**
		 * Tests an element: the result is {@code true} if the element is {@code null} or if this criteria has no
		 * conditions.
		 *
		 * @param entity the element to test
		 * @return the result
		 */
		public boolean testWithTrueResultForNullEntityOrTrueResultForNullPredicate(E entity) {
			return Optional.ofNullable(entity).map(ent -> getPredicateOrTruePredicateIfPredicateIsNull().test(ent)).orElseGet(() ->
				true
			);
		}

		/**
		 * Tests an element: the result is {@code false} if the element is {@code null} or if this criteria has no
		 * conditions.
		 *
		 * @param entity the element to test
		 * @return the result
		 */
		public boolean testWithFalseResultForNullEntityOrFalseResultForNullPredicate(E entity) {
			return Optional.ofNullable(entity).map(ent -> getPredicateOrFalsePredicateIfPredicateIsNull().test(ent)).orElseGet(() ->
				false
			);
		}

		/**
		 * Tests an element: the result is {@code true} if the element is {@code null}, and {@code false} if this
		 * criteria has no conditions.
		 *
		 * @param entity the element to test
		 * @return the result
		 */
		public boolean testWithTrueResultForNullEntityOrFalseResultForNullPredicate(E entity) {
			return Optional.ofNullable(entity).map(ent -> getPredicateOrFalsePredicateIfPredicateIsNull().test(ent)).orElseGet(() ->
				true
			);
		}

		private Predicate<E> getPredicate(boolean defaultResult) {
			return this.predicate != null?
					(entity) -> {
						return this.predicate.test(entity);
				} :
				(entity) -> {
					return defaultResult;
				};
		}

		/**
		 * Tells whether this criteria has no conditions.
		 *
		 * @return {@code true} if no condition has been added
		 */
		public boolean hasNoPredicate() {
			return this.predicate == null;
		}

		/**
		 * Creates a copy of this criteria, with the same conditions.
		 *
		 * @return the copy
		 */
		public C createCopy() {
			C copy = newInstance();
			copy.predicate = this.predicate;
			copy.logicalOperator = this.logicalOperator;
			return copy;
		}

		/**
		 * Creates a new criteria of the same class as this one, without conditions, through its constructor without
		 * parameters, even if it is not accessible.
		 *
		 * @return the new criteria
		 */
		protected C newInstance() {
			return Executor.get(() -> {
				return (C)Constructors.newInstanceDirectOf(this.getClass());
			});
		}
	}
}
