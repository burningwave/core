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
package org.burningwave.core.iterable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.burningwave.core.concurrent.QueuedTaskExecutor;
import org.burningwave.core.function.ThrowingBiConsumer;
import org.burningwave.core.function.ThrowingConsumer;
import org.burningwave.core.iterable.Properties.Event;


/**
 * Iterates collections, arrays and maps, also in parallel, and resolves the values of the properties of a map,
 * placeholders included.
 * <p>
 * The values of a property can contain placeholders, such as {@code ${other-property}} or
 * {@code ${system.properties:java.class.path}}, and more values separated by the values separator, a semicolon by
 * default:
 * <pre>{@code
 * Map<String, String> config = new HashMap<>();
 * config.put("paths.libs", "${user.home}/lib1.jar;${user.home}/lib2.jar");
 * config.put("user.home", "/home/user");
 * Collection<String> libs = IterableObjectHelper.resolveStringValues(
 *     ResolveConfig.forNamedKey("paths.libs").on(config)
 * );
 * }</pre>
 * The iterations are configured through an {@link IterationConfig}: they run in parallel, through tasks of the
 * background executor or through threads of the library, when the collection is large enough and there are threads
 * available:
 * <pre>{@code
 * Collection<String> upperCaseNames = IterableObjectHelper.iterateAndGet(
 *     IterationConfig.of(names).withOutput(new ArrayList<String>()).withAction((name, outputHandler) ->
 *         outputHandler.accept(output -> output.add(name.toUpperCase()))
 *     )
 * );
 * }</pre>
 * The component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#IterableObjectHelper}.
 */
@SuppressWarnings("unchecked")
public interface IterableObjectHelper {

	/**
	 * The configuration of the iterable object helper.
	 */
	public static abstract class Configuration {
		/**
		 * The keys of the configuration properties of the iterable object helper.
		 */
		public static abstract class Key {
			/**
			 * The key of the property that sets the separator of the values of a property, a semicolon by default.
			 */
			public final static String DEFAULT_VALUES_SEPERATOR = "iterable-object-helper.default-values-separator";
			/**
			 * The key of the property that sets the maximum number of running threads beyond which an iteration is no
			 * longer parallel: by default {@code autodetect}, which derives it from the configuration of the thread
			 * supplier.
			 */
			public final static String PARELLEL_ITERATION_APPLICABILITY_MAX_RUNTIME_THREAD_COUNT_THRESHOLD =
				"iterable-object-helper.parallel-iteration.applicability.max-runtime-thread-count-threshold";
			/**
			 * The key of the property that sets the minimum size of a collection iterated in parallel, 2 by default; a
			 * negative value disables the parallel iteration by default.
			 */
			public final static String PARELLEL_ITERATION_APPLICABILITY_DEFAULT_MINIMUM_COLLECTION_SIZE =
				"iterable-object-helper.parallel-iteration.applicability.default-minimum-collection-size";
			/**
			 * The key of the property that lists the types of output collections that support the parallel iteration,
			 * that is the thread safe collections, such as {@code CopyOnWriteArrayList}: with an output collection of
			 * another type the iteration is not parallel.
			 */
			public final static String PARELLEL_ITERATION_APPLICABILITY_OUTPUT_COLLECTION_ENABLED_TYPES =
				"iterable-object-helper.parallel-iteration.applicability.output-collection-enabled-types";
		}

		/**
		 * The default values of the configuration properties of the iterable object helper.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(Key.DEFAULT_VALUES_SEPERATOR, ";");

			defaultValues.put(Key.PARELLEL_ITERATION_APPLICABILITY_MAX_RUNTIME_THREAD_COUNT_THRESHOLD, "autodetect");

			defaultValues.put(Key.PARELLEL_ITERATION_APPLICABILITY_DEFAULT_MINIMUM_COLLECTION_SIZE, 2);

			String defaultValuesSeparator = (String)defaultValues.get(Key.DEFAULT_VALUES_SEPERATOR);
			//The semicolons in this value will be replaced by the method StaticComponentContainer.adjustConfigurationValues
			defaultValues.put(
				Key.PARELLEL_ITERATION_APPLICABILITY_OUTPUT_COLLECTION_ENABLED_TYPES,
				ConcurrentHashMap.class.getName() + "$CollectionView" + defaultValuesSeparator +
				Collections.class.getName() + "$SynchronizedCollection" + defaultValuesSeparator +
				CopyOnWriteArrayList.class.getName() + defaultValuesSeparator +
				CopyOnWriteArraySet.class.getName() + defaultValuesSeparator +
				BlockingQueue.class.getName() + defaultValuesSeparator +
				ConcurrentSkipListSet.class.getName() + defaultValuesSeparator +
				ConcurrentSkipListMap.class.getName() + "$EntrySet" + defaultValuesSeparator +
				ConcurrentSkipListMap.class.getName() + "$KeySet" + defaultValuesSeparator +
				ConcurrentSkipListMap.class.getName() + "$Values" + defaultValuesSeparator
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#IterableObjectHelper}.
	 *
	 * @param config the configuration, which the component listens to
	 * @return the new component
	 */
	public static IterableObjectHelper create(Map<?, ?> config) {
		IterableObjectHelperImpl iterableObjectHelper = new IterableObjectHelperImpl(config);
		iterableObjectHelper.checkAndListenTo(config);
		return iterableObjectHelper;
	}

	/**
	 * Returns the default predicate that tells whether a collection or an array is large enough to be iterated in
	 * parallel.
	 *
	 * @return the predicate
	 */
	public Predicate<Object> getDefaultMinimumCollectionSizeForParallelIterationPredicate();

	/**
	 * Returns the separator of the values of a property.
	 *
	 * @return the separator
	 */
	public String getDefaultValuesSeparator();

	/**
	 * Applies the changes of the properties of its configuration to this component.
	 *
	 * @param <K> the type of the keys
	 * @param <V> the type of the values
	 * @param properties the properties that changed
	 * @param event the kind of change
	 * @param key the key of the property that changed
	 * @param newValue the new value
	 * @param previousValue the previous value
	 */
	public <K, V> void processChangeNotification(Properties properties, Event event, K key, V newValue, V previousValue);

	/**
	 * Removes all the entries of a map one by one, through its iterator.
	 *
	 * @param <K> the type of the keys
	 * @param <V> the type of the values
	 * @param map the map
	 */
	public <K, V> void deepClear(Map<K, V> map);

	/**
	 * Removes all the entries of a map one by one and passes each of them to a destroyer: the exceptions of the
	 * destroyer are logged.
	 *
	 * @param <K> the type of the keys
	 * @param <V> the type of the values
	 * @param <E> the type of the exception of the destroyer
	 * @param map the map
	 * @param itemDestroyer the destroyer, which receives the key and the value of each entry
	 * @throws E never, since the exceptions are logged
	 */
	public <K, V, E extends Throwable> void deepClear(Map<K, V> map, ThrowingBiConsumer<K, V, E> itemDestroyer) throws E;

	/**
	 * Removes all the elements of a collection one by one, through its iterator.
	 *
	 * @param <V> the type of the elements
	 * @param map the collection
	 */
	public <V> void deepClear(Collection<V> map);

	/**
	 * Removes all the elements of a collection one by one and passes each of them to a destroyer. Because of a defect,
	 * it currently removes an element before reading it, so with a non-empty collection it throws an
	 * {@link IllegalStateException}.
	 *
	 * @param <V> the type of the elements
	 * @param <E> the type of the exception of the destroyer
	 * @param map the collection
	 * @param itemDestroyer the destroyer
	 * @throws E if the destroyer throws it
	 */
	public <V, E extends Throwable> void deepClear(Collection<V> map, ThrowingConsumer<V, E> itemDestroyer) throws E;

	/**
	 * Returns the base collection, or the default one if there is no base collection, with the elements of the
	 * additional collection added.
	 *
	 * @param <T> the type of the elements
	 * @param baseCollectionSupplier the supplier of the base collection, which can return {@code null}
	 * @param additionalCollectionSupplier the supplier of the additional collection, which can return {@code null}
	 * @param defaultCollectionSupplier the supplier of the default collection
	 * @return the merged collection, which is the base or the default collection itself
	 */
	public <T> Collection<T> merge(
		Supplier<Collection<T>> baseCollectionSupplier,
		Supplier<Collection<T>> additionalCollectionSupplier,
		Supplier<Collection<T>> defaultCollectionSupplier
	);

	/**
	 * Returns a random element of a collection.
	 *
	 * @param <T> the type of the elements
	 * @param coll the collection
	 * @return the element, or {@code null} if the collection is empty
	 */
	public <T> T getRandom(Collection<T> coll);

	/**
	 * Returns a stream of the elements of a collection, of an array of objects or of the entries of a map.
	 *
	 * @param <T> the type of the elements
	 * @param object the collection, the array or the map
	 * @return the stream, or {@code null} for the other objects
	 */
	public <T> Stream<T> retrieveStream(Object object);

	/**
	 * Returns the number of elements of a collection, of an array of objects or of the entries of a map.
	 *
	 * @param object the collection, the array or the map
	 * @return the number of elements
	 */
	public long getSize(Object object);


	/**
	 * Resolves the value of a property, replacing its placeholders: if the value of the property is not a string, it is
	 * returned as it is. If the property has more than one value, this method throws an {@link Exception}, even though
	 * it does not declare it.
	 *
	 * @param <T> the type of the value
	 * @param config the key of the property, the map and the other settings
	 * @return the value, or {@code null} if the property is not set
	 */
	public <T> T resolveValue(ResolveConfig.ForNamedKey config);

	/**
	 * Resolves the value of the properties whose key matches a predicate. Because of a defect, it currently looks for
	 * the predicate itself as a key, so it returns {@code null}: use
	 * {@link #resolveValues(ResolveConfig.ForAllKeysThat)}.
	 *
	 * @param <K> the type of the keys
	 * @param <T> the type of the value
	 * @param config the predicate on the keys, the map and the other settings
	 * @return the value
	 */
	public <K, T> T resolveValue(ResolveConfig.ForAllKeysThat<K> config);

	/**
	 * Resolves the value of a property as a string, replacing its placeholders: see
	 * {@link #resolveValue(ResolveConfig.ForNamedKey)}.
	 *
	 * @param config the key of the property, the map and the other settings
	 * @return the value, or {@code null} if the property is not set
	 */
	public String resolveStringValue(ResolveConfig.ForNamedKey config);

	/**
	 * Resolves the value of the properties whose key matches a predicate as a string: see
	 * {@link #resolveValue(ResolveConfig.ForAllKeysThat)}, which has the same defect.
	 *
	 * @param <K> the type of the keys
	 * @param config the predicate on the keys, the map and the other settings
	 * @return the value
	 */
	public <K> String resolveStringValue(ResolveConfig.ForAllKeysThat<K> config);


	/**
	 * Resolves the values of a property, replacing its placeholders and splitting it through the values separator.
	 *
	 * @param <T> the type of the values
	 * @param config the key of the property, the map and the other settings
	 * @return the values
	 */
	public <T> Collection<T> resolveValues(ResolveConfig.ForNamedKey config);

	/**
	 * Resolves the values of the properties whose key matches a predicate.
	 *
	 * @param <K> the type of the keys
	 * @param <V> the type of the values of the result
	 * @param config the predicate on the keys, the map and the other settings
	 * @return the values, mapped by key
	 */
	public <K, V> Map<K, V> resolveValues(ResolveConfig.ForAllKeysThat<K> config);

	/**
	 * Resolves the values of a property as strings, replacing its placeholders and splitting it through the values
	 * separator.
	 *
	 * @param config the key of the property, the map and the other settings
	 * @return the values
	 */
	public Collection<String> resolveStringValues(ResolveConfig.ForNamedKey config);

	/**
	 * Resolves the values, as strings, of the properties whose key matches a predicate.
	 *
	 * @param <K> the type of the keys
	 * @param config the predicate on the keys, the map and the other settings
	 * @return the values, mapped by key
	 */
	public <K> Map<K, Collection<String>> resolveStringValues(ResolveConfig.ForAllKeysThat<K> config);


	/**
	 * Returns all the placeholders in the string values of a map, such as {@code ${other-property}}.
	 *
	 * @param map the map
	 * @return the placeholders
	 */
	public Collection<String> getAllPlaceHolders(Map<?, ?> map);

	/**
	 * Returns the placeholders in the string values of the properties of a map whose key matches a predicate.
	 *
	 * @param map the map
	 * @param propertyFilter the predicate on the keys
	 * @return the placeholders
	 */
	public Collection<String> getAllPlaceHolders(Map<?, ?> map, Predicate<String> propertyFilter);

	/**
	 * Returns the placeholders that the value of a property contains, directly or through other placeholders.
	 *
	 * @param map the map
	 * @param propertyName the key of the property
	 * @return the placeholders
	 */
	public Collection<String> getAllPlaceHolders(Map<?, ?> map, String propertyName);

	/**
	 * Iterates a collection, an array or a map and returns the output collection filled by the action.
	 *
	 * @param <I> the type of the elements
	 * @param <IC> the type of the iterated object
	 * @param <O> the type of the elements of the output
	 * @param <OC> the type of the output collection
	 * @param config the configuration of the iteration
	 * @return the output collection
	 */
	public <I, IC, O, OC> OC iterateAndGet(
		IterableObjectHelper.IterationConfig.WithOutputOfCollection<I, IC, O, OC> config
	);

	/**
	 * Iterates a collection, an array or a map and returns the output map filled by the action.
	 *
	 * @param <I> the type of the elements
	 * @param <IC> the type of the iterated object
	 * @param <K> the type of the keys of the output
	 * @param <O> the type of the values of the output
	 * @param <OM> the type of the output map
	 * @param config the configuration of the iteration
	 * @return the output map
	 */
	public <I, IC, K, O, OM> OM iterateAndGet(
		IterableObjectHelper.IterationConfig.WithOutputOfMap<I, IC, K, O, OM> config
	);

	/**
	 * Iterates a collection, an array or a map, applying the action of the configuration to each element.
	 *
	 * @param <I> the type of the elements
	 * @param <IC> the type of the iterated object
	 * @param config the configuration of the iteration
	 */
	public <I, IC> void iterate(IterationConfig<I, IC, ?> config);

	/**
	 * Creates, without submitting it, a background task that executes
	 * {@link #iterateAndGet(IterationConfig.WithOutputOfCollection)}.
	 *
	 * @param <I> the type of the elements
	 * @param <IC> the type of the iterated object
	 * @param <O> the type of the elements of the output
	 * @param <OC> the type of the output collection
	 * @param config the configuration of the iteration
	 * @return the task
	 */
	public <I, IC, O, OC> QueuedTaskExecutor.ProducerTask<OC> createIterateAndGetTask(
		IterableObjectHelper.IterationConfig.WithOutputOfCollection<I, IC, O, OC> config
	);

	/**
	 * Creates, without submitting it, a background task that executes
	 * {@link #iterateAndGet(IterationConfig.WithOutputOfMap)}.
	 *
	 * @param <I> the type of the elements
	 * @param <IC> the type of the iterated object
	 * @param <K> the type of the keys of the output
	 * @param <O> the type of the values of the output
	 * @param <OM> the type of the output map
	 * @param config the configuration of the iteration
	 * @return the task
	 */
	public <I, IC, K, O, OM> QueuedTaskExecutor.ProducerTask<OM> createIterateAndGetTask(
		IterableObjectHelper.IterationConfig.WithOutputOfMap<I, IC, K, O, OM> config
	);

	/**
	 * Creates, without submitting it, a background task that executes {@link #iterate(IterationConfig)}.
	 *
	 * @param <I> the type of the elements
	 * @param <IC> the type of the iterated object
	 * @param config the configuration of the iteration
	 * @return the task
	 */
	public <I, IC> QueuedTaskExecutor.Task createIterateTask(IterationConfig<I, IC, ?> config);

	/**
	 * Tells whether the value of a property contains an object: a string value contains the strings that are part of
	 * it, also through its placeholders.
	 *
	 * @param map the map
	 * @param key the key of the property
	 * @param object the object
	 * @return {@code true} if the value contains the object
	 */
	public boolean containsValue(Map<?, ?> map, String key, Object object);

	/**
	 * Updates a map with the content of another one: it removes the keys that the other map does not have and adds the
	 * new ones. Because of a defect, the values of the keys present in both maps are currently not updated.
	 *
	 * @param <K> the type of the keys
	 * @param <V> the type of the values
	 * @param source the map to update
	 * @param newValues the new content
	 */
	public <K, V> void refresh(Map<K, V> source, Map<K, V> newValues);

	/**
	 * Tells whether the value of a property contains an object, as {@link #containsValue(Map, String, Object)} does,
	 * using the default values for the properties that are not in the map.
	 *
	 * @param map the map
	 * @param key the key of the property
	 * @param object the object
	 * @param defaultValues the default values
	 * @return {@code true} if the value contains the object
	 */
	public boolean containsValue(Map<?, ?> map, String key, Object object, Map<?, ?> defaultValues);

	/**
	 * Formats a map of properties as in a properties file, sorted by key, with each value on its own lines.
	 *
	 * @param map the map
	 * @param valuesSeparator the separator of the values, after which the lines are broken
	 * @param marginTabCount the number of tabs before each line
	 * @return the formatted text
	 */
	public String toPrettyString(Map<?, ?> map, String valuesSeparator, int marginTabCount);

	/**
	 * Formats a map as a list of key and value pairs, one per line.
	 *
	 * @param <K> the type of the keys
	 * @param <V> the type of the values
	 * @param map the map
	 * @param marginTabCount the number of tabs before each line
	 * @return the formatted text
	 */
	public <K, V> String toString(Map<K, V> map, int marginTabCount);

	/**
	 * Stops the current iteration, in all its threads: call it from the action of an iteration. It throws
	 * {@link TerminateIteration#NOTIFICATION}, which the iteration catches.
	 *
	 * @param <T> the return type, to use the method in an expression
	 * @return never
	 */
	public default <T> T terminateIteration() {
		return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(TerminateIteration.NOTIFICATION);
	}

	/**
	 * Stops the part of the current iteration executed by the current thread: call it from the action of an iteration.
	 * It throws {@link TerminateIteration#ONLY_FOR_THE_CURRENT_THREAD_NOTIFICATION}.
	 *
	 * @param <T> the return type, to use the method in an expression
	 * @return never
	 */
	public default <T> T terminateCurrentThreadIteration() {
		return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(TerminateIteration.ONLY_FOR_THE_CURRENT_THREAD_NOTIFICATION);
	}

	/**
	 * Tells whether an exception is one of the notifications thrown to stop an iteration.
	 *
	 * @param exc the exception
	 * @return {@code true} if it is a notification of {@link TerminateIteration}
	 */
	public default boolean isIterationTerminatedNotification(Throwable exc) {
		return exc instanceof TerminateIteration;
	}

	/**
	 * Formats a map as a list of key and value pairs, one per line, converting the keys and the values through
	 * functions.
	 *
	 * @param <K> the type of the keys
	 * @param <V> the type of the values
	 * @param map the map
	 * @param keyTransformer the function that converts a key into text
	 * @param valueTransformer the function that converts a value into text
	 * @param marginTabCount the number of tabs before each line
	 * @return the formatted text
	 */
	public <K, V> String toString(
		Map<K, V> map,
		Function<K, String> keyTransformer,
		Function<V, String> valueTransformer,
		int marginTabCount
	);

	/**
	 * The notification thrown to stop an iteration: see {@link IterableObjectHelper#terminateIteration()}.
	 */
	public static class TerminateIteration extends RuntimeException {
		private static final long serialVersionUID = 4182825598193659018L;

		/**
		 * The notification that stops the whole iteration.
		 */
		public static final TerminateIteration NOTIFICATION;
		/**
		 * The notification that stops the part of the iteration executed by the current thread.
		 */
		public static final TerminateIteration ONLY_FOR_THE_CURRENT_THREAD_NOTIFICATION;

		static {
			NOTIFICATION = new IterableObjectHelper.TerminateIteration();
			ONLY_FOR_THE_CURRENT_THREAD_NOTIFICATION = new IterableObjectHelper.TerminateIteration();
		}

        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }

	}


	/**
	 * The configuration of an iteration: the object to iterate, the action, the optional output, whether the iteration
	 * can run in parallel and how.
	 *
	 * @param <I> the type of the elements
	 * @param <IC> the type of the iterated object
	 * @param <C> the type of the configuration
	 */
	public static interface IterationConfig<I, IC, C extends IterationConfig<I, IC, C>> {


		/**
		 * Creates the configuration of the iteration of the entries of a map.
		 *
		 * @param <J> the type of the keys
		 * @param <I> the type of the elements
		 * @param <C> the type of the configuration
		 * @param input the map to iterate
		 * @return the new configuration
		 */
		public static <J, I, C extends IterationConfig<Map.Entry<J, I>, Collection<I>, C>> C of(Map<J, I> input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Map.Entry<J, I>, Collection<I>>(input != null ? input.entrySet() : null);
		}

		/**
		 * Creates the configuration of the iteration of a collection.
		 *
		 * @param <I> the type of the elements
		 * @param <C> the type of the configuration
		 * @param input the collection to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<I, Collection<I>, C>> C of(Collection<I> input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<I, Collection<I>>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of objects.
		 *
		 * @param <I> the type of the elements
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<I, I[], C>> C of(I[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<I, I[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of ints.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Integer, int[], C>> C ofInts(int[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Integer, int[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of longs.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Long, long[], C>> C ofLongs(long[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Long, long[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of floats.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Float, float[], C>> C ofFloats(float[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Float, float[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of doubles.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Double, double[], C>> C ofDoubles(double[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Double, double[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of booleans.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Boolean, boolean[], C>> C ofBooleans(boolean[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Boolean, boolean[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of bytes.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Byte, byte[], C>> C ofBytes(byte[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Byte, byte[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of an array of chars.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Character, char[], C>> C ofChars(char[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Character, char[]>(input);
		}

		/**
		 * Creates the configuration of the iteration of the entries of a map, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <J> the type of the keys
		 * @param <I> the type of the elements
		 * @param <C> the type of the configuration
		 * @param input the map to iterate
		 * @return the new configuration
		 */
		public static <J, I, C extends IterationConfig<Map.Entry<J, I>, Collection<I>, C>> C ofNullable(Map<J, I> input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Map.Entry<J, I>, Collection<I>>(input != null ? input.entrySet() : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of a collection, which can be {@code null}: in that case there is
		 * nothing to iterate.
		 *
		 * @param <I> the type of the elements
		 * @param <C> the type of the configuration
		 * @param input the collection to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<I, Collection<I>, C>> C ofNullable(Collection<I> input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<I, Collection<I>>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of objects, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <I> the type of the elements
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<I, I[], C>> C ofNullable(I[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<I, I[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of ints, which can be {@code null}: in that case there
		 * is nothing to iterate.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Integer, int[], C>> C ofNullableInts(int[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Integer, int[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of longs, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Long, long[], C>> C ofNullableLongs(long[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Long, long[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of floats, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Float, float[], C>> C ofNullableFloats(float[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Float, float[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of doubles, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Double, double[], C>> C ofNullableDoubles(double[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Double, double[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of booleans, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Boolean, boolean[], C>> C ofNullableBooleans(boolean[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Boolean, boolean[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of bytes, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Byte, byte[], C>> C ofNullableBytes(byte[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Byte, byte[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Creates the configuration of the iteration of an array of chars, which can be {@code null}: in that case
		 * there is nothing to iterate.
		 *
		 * @param <I> not used
		 * @param <C> the type of the configuration
		 * @param input the array to iterate
		 * @return the new configuration
		 */
		public static <I, C extends IterationConfig<Character, char[], C>> C ofNullableChars(char[] input) {
			return (C)new IterableObjectHelperImpl.Iterator.Config<Character, char[]>(input != null ? input : IterableObjectHelperImpl.Iterator.NO_ITEMS);
		}

		/**
		 * Sets the action applied to each element.
		 *
		 * @param action the action
		 * @return this configuration
		 */
		public C withAction(Consumer<I> action);

		/**
		 * Sets an output collection, which the action fills through the handler it receives: see
		 * {@link WithOutputOfCollection#withAction(BiConsumer)}.
		 *
		 * @param <O> the type of the elements of the output
		 * @param <OC> the type of the output collection
		 * @param output the output collection
		 * @return the configuration with the output
		 */
		public <O, OC extends Collection<O>> WithOutputOfCollection<I, IC, O, OC> withOutput(OC output);

		/**
		 * Sets an output map, which the action fills through the handler it receives: see
		 * {@link WithOutputOfMap#withAction(BiConsumer)}.
		 *
		 * @param <K> the type of the keys of the output
		 * @param <O> the type of the values of the output
		 * @param <OM> the type of the output map
		 * @param output the output map
		 * @return the configuration with the output
		 */
		public <K, O, OM extends Map<K, O>> WithOutputOfMap<I, IC, K, O, OM> withOutput(OM output);

		/**
		 * Sets the predicate that tells whether the iterated object is iterated in parallel, instead of the default
		 * one, based on its size.
		 *
		 * @param predicate the predicate, which receives the iterated object
		 * @return this configuration
		 */
		public C parallelIf(Predicate<IC> predicate);

		/**
		 * Sets the priority of the threads of the iteration.
		 *
		 * @param priority the thread priority, or {@code null} for the priority of the calling thread
		 * @return this configuration
		 */
		public C withPriority(Integer priority);

		/**
		 * Makes the parallel iteration run through tasks of the background executor, which is the default.
		 *
		 * @return this configuration
		 */
		public C taskBased();

		/**
		 * Makes the parallel iteration run through threads of the thread supplier.
		 *
		 * @return this configuration
		 */
		public C threadBased();

		/**
		 * The configuration of an iteration that fills an output map.
		 *
		 * @param <I> the type of the elements
		 * @param <IC> the type of the iterated object
		 * @param <K> the type of the keys of the output
		 * @param <O> the type of the values of the output
		 * @param <OM> the type of the output map
		 */
		public static class WithOutputOfMap<I, IC, K, O, OM> extends IterableObjectHelperImpl.Iterator.Config.WithOutput<I, IC, WithOutputOfMap<I, IC, K, O, OM>> {

			WithOutputOfMap(IterableObjectHelperImpl.Iterator.Config<I, IC> configuration) {
				super(configuration);
			}

			/**
			 * Sets the action applied to each element: it receives the element and a handler, to which it passes the
			 * operation that writes the output map, so that the writes are synchronized when the iteration runs in
			 * parallel.
			 *
			 * @param action the action
			 * @return this configuration
			 */
			public WithOutputOfMap<I, IC, K, O, OM> withAction(BiConsumer<I, Consumer<Consumer<OM>>> action) {
				wrappedConfiguration.withAction(action);
				return this;
			}

		}

		/**
		 * The configuration of an iteration that fills an output collection.
		 *
		 * @param <I> the type of the elements
		 * @param <IC> the type of the iterated object
		 * @param <O> the type of the elements of the output
		 * @param <OC> the type of the output collection
		 */
		public static class WithOutputOfCollection<I, IC, O, OC> extends IterableObjectHelperImpl.Iterator.Config.WithOutput<I, IC, WithOutputOfCollection<I, IC, O, OC>> {

			WithOutputOfCollection(IterableObjectHelperImpl.Iterator.Config<I, IC> configuration) {
				super(configuration);
			}

			/**
			 * Sets the action applied to each element: it receives the element and a handler, to which it passes the
			 * operation that writes the output collection, so that the writes are synchronized when the iteration runs
			 * in parallel.
			 *
			 * @param action the action
			 * @return this configuration
			 */
			public WithOutputOfCollection<I, IC, O, OC> withAction(BiConsumer<I, Consumer<Consumer<OC>>> action) {
				wrappedConfiguration.withAction(action);
				return this;
			}

		}

	}


	/**
	 * The configuration of the resolution of the values of properties: the key, or the predicate on the keys, the map,
	 * the default values, the separators and how the unresolved placeholders are treated.
	 *
	 * @param <T> the type of the configuration
	 * @param <K> the type of the filter of the keys
	 */
	public static class ResolveConfig<T, K> {

		Map<?,?> map;
		K filter;
		String valuesSeparator;
		String defaultValueSeparator;
		boolean deleteUnresolvedPlaceHolder;
		Map<?,?> defaultValues;

		private ResolveConfig(K filter) {
			this.filter = filter;
		}

		/**
		 * Creates the configuration of the resolution of a property.
		 *
		 * @param key the key of the property
		 * @return the new configuration
		 */
		public static ForNamedKey forNamedKey(Object key) {
			return new ForNamedKey(key);
		}

		/**
		 * Creates the configuration of the resolution of the properties whose key matches a predicate.
		 *
		 * @param <K> the type of the keys
		 * @param filter the predicate on the keys
		 * @return the new configuration
		 */
		public static <K> ForAllKeysThat<K> forAllKeysThat(Predicate<K> filter) {
			return new ForAllKeysThat<>(filter);
		}

		/**
		 * Sets the map that contains the properties.
		 *
		 * @param map the map
		 * @return this configuration
		 */
		public T on(Map<?,?> map) {
			this.map = map;
			return (T)this;
		}

		/**
		 * Sets the values used for the properties, and for the placeholders, that are not in the map.
		 *
		 * @param defaultValues the default values
		 * @return this configuration
		 */
		public T withDefaultValues(Map<?,?> defaultValues) {
			this.defaultValues = defaultValues;
			return (T)this;
		}

		/**
		 * Sets the separator through which the values of the properties are split.
		 *
		 * @param valuesSeparator the separator
		 * @return this configuration
		 */
		public T withValuesSeparator(String valuesSeparator) {
			this.valuesSeparator = valuesSeparator;
			return (T)this;
		}

		/**
		 * Sets the separator used to split the values when no values separator is set.
		 *
		 * @param defaultValueSeparator the separator
		 * @return this configuration
		 */
		public T withDefaultValueSeparator(String defaultValueSeparator) {
			this.defaultValueSeparator = defaultValueSeparator;
			return (T)this;
		}

		/**
		 * Sets whether the values that contain placeholders that cannot be resolved are removed.
		 *
		 * @param flag {@code true} to remove them
		 * @return this configuration
		 */
		public T deleteUnresolvedPlaceHolder(boolean flag) {
			this.deleteUnresolvedPlaceHolder = flag;
			return (T)this;
		}

		/**
		 * The configuration of the resolution of a property.
		 */
		public static class ForNamedKey extends ResolveConfig<ForNamedKey, Object> {
			private ForNamedKey(Object filter) {
				super(filter);
			}
		}

		/**
		 * The configuration of the resolution of the properties whose key matches a predicate.
		 *
		 * @param <K> the type of the keys
		 */
		public static class ForAllKeysThat<K> extends ResolveConfig<ForAllKeysThat<K>, Predicate<K>> {
			private ForAllKeysThat(Predicate<K> filter) {
				super(filter);
			}
		}

	}

}
