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

import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Objects;
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.burningwave.core.Component;
import org.burningwave.core.classes.SearchContext.InitContext;
import org.burningwave.core.io.FileSystemItem;
import org.burningwave.core.io.PathHelper;
import org.burningwave.core.iterable.IterableObjectHelper.IterationConfig;
import org.burningwave.core.iterable.Properties;
import org.burningwave.core.iterable.Properties.Event;

/**
 * The common interface of the hunters, which scan paths, such as class paths, folders and archives, for the classes
 * that match a {@link SearchConfig}: {@link ClassHunter} returns the classes found, {@link ClassPathHunter} the class
 * paths that contain them and {@link ByteCodeHunter} their byte code.
 * <p>
 * The classes found are loaded through a {@link PathScannerClassLoader}, by default the one supplied by the component
 * container of the hunter, and the scanned paths are cached by that class loader, so that the next searches on the same
 * paths are faster. The search results keep resources and must be closed when they are no longer needed:
 * <pre>{@code
 * ClassHunter classHunter = ComponentContainer.getInstance().getClassHunter();
 * try (ClassHunter.SearchResult result = classHunter.findBy(
 *     SearchConfig.byCriteria(
 *         ClassCriteria.create().allThoseThatMatch(cls -> cls.getAnnotation(Deprecated.class) != null)
 *     )
 * )) {
 *     Collection<Class<?>> deprecatedClasses = result.getClasses();
 * }
 * }</pre>
 *
 * @param <I> the type of the items found
 * @param <R> the type of the search result
 */
public interface ClassPathScanner<I, R extends SearchResult<I>> {

	/**
	 * The configuration of the hunters that is common to all of them.
	 */
	public static abstract class Configuration {
		/**
		 * The keys of the configuration properties common to all the hunters.
		 */
		public static abstract class Key {

			/**
			 * The key of the property that sets how the hunters recognize the class files, by default the value of the
			 * {@code path-scanner-class-loader.search-config.check-file-option} property, that is
			 * {@code checkFileName}: see
			 * {@link org.burningwave.core.io.FileSystemItem.Criteria#forClassTypeFiles(String)}.
			 */
			public final static String DEFAULT_CHECK_FILE_OPTIONS = "hunters.default-search-config.check-file-option";
			/**
			 * The key of the group of paths scanned when a {@link SearchConfig} has no paths: by default the class path
			 * of the JVM, the jar files in the {@code lib} folders of the Java home and the jmod files of the JDK.
			 */
			public static final String DEFAULT_SEARCH_CONFIG_PATHS = PathHelper.Configuration.Key.PATHS_PREFIX + "hunters.default-search-config.paths";

		}

		/**
		 * The default values of the properties common to all the hunters.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(
				Key.DEFAULT_SEARCH_CONFIG_PATHS,
				PathHelper.Configuration.Key.MAIN_CLASS_PATHS_PLACE_HOLDER + IterableObjectHelper.getDefaultValuesSeparator() +
				"${" + PathHelper.Configuration.Key.MAIN_CLASS_PATHS_EXTENSION + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${" + PathHelper.Configuration.Key.MAIN_CLASS_REPOSITORIES + "}" + IterableObjectHelper.getDefaultValuesSeparator()
			);
			defaultValues.put(
				Key.DEFAULT_CHECK_FILE_OPTIONS,
				"${" + PathScannerClassLoader.Configuration.Key.SEARCH_CONFIG_CHECK_FILE_OPTION + "}"
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	/**
	 * Scans the paths of the {@link Configuration.Key#DEFAULT_SEARCH_CONFIG_PATHS default group} for all the classes.
	 *
	 * @return the search result, which must be closed when it is no longer needed
	 */
	public R find();

	/**
	 * Scans the paths set in the search configuration, or the ones of the
	 * {@link Configuration.Key#DEFAULT_SEARCH_CONFIG_PATHS default group} if it has none, for the classes that match
	 * its {@link ClassCriteria}. The classes that cannot be loaded are skipped and listed by
	 * {@link SearchResult#getSkippedClassNames()}.
	 * <p>
	 * By default the search runs in the calling thread and this method returns when it ends: if the configuration sets
	 * {@link SearchConfig#waitForSearchEnding(boolean) waitForSearchEnding(false)}, the search runs in a background
	 * task and this method returns immediately.
	 *
	 * @param searchConfig the search configuration: the hunter works on a copy of it, so it can be reused for other
	 * searches
	 * @return the search result, which must be closed when it is no longer needed
	 */
	public R findBy(SearchConfig searchConfig);

	/**
	 * The base class of the hunters.
	 *
	 * @param <I> the type of the items found
	 * @param <C> the type of the search context
	 * @param <R> the type of the search result
	 */
	static abstract class Abst<I, C extends SearchContext<I>, R extends SearchResult<I>> implements Component {

		PathHelper pathHelper;
		Function<InitContext, C> contextSupplier;
		Function<C, R> resultSupplier;
		Map<?, ?> config;
		Collection<SearchResult<I>> searchResults;
		String instanceId;
		ClassLoaderManager<PathScannerClassLoader> defaultPathScannerClassLoaderManager;

		Abst(
			PathHelper pathHelper,
			Function<InitContext, C> contextSupplier,
			Function<C, R> resultSupplier,
			Object defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier,
			Map<?, ?> config
		) {
			this.pathHelper = pathHelper;
			this.contextSupplier = contextSupplier;
			this.resultSupplier = resultSupplier;
			this.config = config;
			this.searchResults = ConcurrentHashMap.newKeySet();
			instanceId = Objects.getCurrentId(this);
			this.defaultPathScannerClassLoaderManager = new ClassLoaderManager<>(
				defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier
			);
			checkAndListenTo(config);
		}

		@Override
		public <K, V> void processChangeNotification(
			Properties properties, Event event, K key, V newValue,
			V previousValue
		) {
			if (event.name().equals(Event.PUT.name())) {
				if (key instanceof String) {
					String keyAsString = (String)key;
					if (keyAsString.startsWith(getNameInConfigProperties() + ".default-path-scanner-class-loader")) {
						this.defaultPathScannerClassLoaderManager.reset();
					}
				}
			}
		}

		abstract String getNameInConfigProperties();

		abstract String getDefaultPathScannerClassLoaderNameInConfigProperties();

		abstract String getDefaultPathScannerClassLoaderCheckFileOptionsNameInConfigProperties();

		PathScannerClassLoader getDefaultPathScannerClassLoader(Object client) {
			return defaultPathScannerClassLoaderManager.get(client);
		}

		/**
		 * Scans the paths of the {@link Configuration.Key#DEFAULT_SEARCH_CONFIG_PATHS default group} for all the
		 * classes.
		 *
		 * @return the search result, which must be closed when it is no longer needed
		 */
		public R find() {
			return findBy(SearchConfig.create());
		}

		/**
		 * Scans the paths set in the search configuration, or the ones of the
		 * {@link Configuration.Key#DEFAULT_SEARCH_CONFIG_PATHS default group} if it has none, for the classes that
		 * match its {@link ClassCriteria}. The classes that cannot be loaded are skipped and listed by
		 * {@link SearchResult#getSkippedClassNames()}.
		 * <p>
		 * By default the search runs in the calling thread and this method returns when it ends: if the configuration
		 * sets {@link SearchConfig#waitForSearchEnding(boolean) waitForSearchEnding(false)}, the search runs in a
		 * background task and this method returns immediately.
		 *
		 * @param input the search configuration: the scanner works on a copy of it, so it can be reused for other
		 * searches
		 * @return the search result, which must be closed when it is no longer needed
		 */
		public R findBy(SearchConfig input) {
			SearchConfig searchConfig = input.isInitialized() ? input : input.createCopy();
			C context = searchConfig.isInitialized() ? searchConfig.getSearchContext() : searchConfig.init(this);
			context.executeSearch(() -> {
				Collection<FileSystemItem> pathsToBeScanned = searchConfig.getPathsToBeScanned();

				IterableObjectHelper.iterate(
					IterationConfig.of(
						IterableObjectHelper.iterateAndGet(
							IterationConfig.of(pathsToBeScanned)
							.withOutput(new ConcurrentHashMap<FileSystemItem, Collection<FileSystemItem>>())
							.withAction(
								(currentScannedPath, outputHandler) -> {
									if (!currentScannedPath.isContainer()) {
										throw new IllegalArgumentException(Strings.compile("{} is not a folder or archive", currentScannedPath.getAbsolutePath()));
									}
									Collection<FileSystemItem> itemsFound = scanAndAddToPathScannerClassLoader(context, currentScannedPath);
									outputHandler.accept(output -> {
										output.put(currentScannedPath, itemsFound);
									});
								}
							).parallelIf(
								searchConfig.getMinimumCollectionSizeForParallelIterationPredicate() != null ?
									searchConfig.getMinimumCollectionSizeForParallelIterationPredicate()::test :
									null
							).withPriority(
								searchConfig.priority
							)
						)
					).withAction(
						currentScannedPath -> {
							testClassCriteriaAndAddItemsToContext(context, currentScannedPath);
						}
					).parallelIf(
						searchConfig.getMinimumCollectionSizeForParallelIterationPredicate() != null ?
							searchConfig.getMinimumCollectionSizeForParallelIterationPredicate()::test :
							null
					).withPriority(
						searchConfig.priority
					)
				);
				Collection<String> skippedClassesNames = context.getSkippedClassNames();
				if (!skippedClassesNames.isEmpty()) {
					ManagedLoggerRepository.logWarn(getClass()::getName, "Skipped classes count: {}", skippedClassesNames.size());
				}
			});
			R searchResult = resultSupplier.apply(context);
			searchResult.setClassPathScanner(this);
			return searchResult;
		}

		Collection<FileSystemItem> scanAndAddToPathScannerClassLoader(
			C context,
			FileSystemItem currentScannedPath
		) {
			SearchConfig searchConfig = context.searchConfig;
			FileSystemItem.Criteria allFileFilters = searchConfig.getAllFileFilters(currentScannedPath);
			PathScannerClassLoader pathScannerClassLoader = context.pathScannerClassLoader;
			if (searchConfig.useDefaultPathScannerClassLoaderAsParent ||
				(!searchConfig.useDefaultPathScannerClassLoaderAsParent && !searchConfig.useDefaultPathScannerClassLoader && searchConfig.pathScannerClassLoader == null)) {
				pathScannerClassLoader.setFileFilter(allFileFilters);
			}
			if (!searchConfig.getRefreshPathIf().test(currentScannedPath) &&
				pathScannerClassLoader.hasBeenCompletelyLoaded(currentScannedPath.getAbsolutePath())) {
				return searchConfig.getFindFunction(currentScannedPath).apply(
					searchConfig.getRefreshPathIf().test(
						currentScannedPath
					) ?	currentScannedPath.refresh() : currentScannedPath,
					searchConfig.getAllFileFilters(currentScannedPath)
				);
			} else {
				return Synchronizer.execute(pathScannerClassLoader.instanceId + "_" + currentScannedPath.getAbsolutePath(), () -> {
					Boolean loadPathCompletely = null;
					FileSystemItem.Criteria allFileFiltersInternal = allFileFilters;
					if (searchConfig.getRefreshPathIf().test(currentScannedPath) ||
						!pathScannerClassLoader.hasBeenCompletelyLoaded(currentScannedPath.getAbsolutePath())) {
						if (!searchConfig.isFileFilterExternallySet() &&
							searchConfig.getFindFunction(currentScannedPath) != FileSystemItem.Find.IN_CHILDREN) {
							loadPathCompletely = Boolean.TRUE;
						} else {
							loadPathCompletely = Boolean.FALSE;
						}
						allFileFiltersInternal = allFileFiltersInternal.and(
							getPathScannerClassLoaderFiller(context, currentScannedPath)
						);
					}
					Collection<FileSystemItem> itemsFound = searchConfig.getFindFunction(currentScannedPath).apply(
						searchConfig.getRefreshPathIf().test(
							currentScannedPath
						) ? currentScannedPath.refresh() : currentScannedPath,
						allFileFiltersInternal
					);
					if (loadPathCompletely != null) {
						pathScannerClassLoader.loadedPaths.put(currentScannedPath.getAbsolutePath(), loadPathCompletely);
					}
					return itemsFound;
				});
			}
		}


		FileSystemItem.Criteria getPathScannerClassLoaderFiller(
			C context,
			FileSystemItem currentScannedPath
		) {
			PathScannerClassLoader pathScannerClassLoader = context.pathScannerClassLoader;
			return FileSystemItem.Criteria.forAllFileThat(fileSystemItem -> {
				JavaClass javaClass = fileSystemItem.toJavaClass();
				try {
					String className = javaClass.getName();
					if (pathScannerClassLoader.loadedByteCodes.get(className) == null &&
						pathScannerClassLoader.notLoadedByteCodes.get(className) == null) {
						pathScannerClassLoader.addByteCode0(className, javaClass.getByteCode());
					}
				} catch (NullPointerException exc) {
					if (javaClass != null) {
						throw exc;
					}
				}
				return true;
			});
		}


		void testClassCriteriaAndAddItemsToContext(
			C context,
			Map.Entry<FileSystemItem, Collection<FileSystemItem>> currentScannedPathAndChildren
		) {
			FileSystemItem currentScannedPath = currentScannedPathAndChildren.getKey();
			String currentScannedAbsolutePath = currentScannedPath.getAbsolutePath();
			FileSystemItem.Criteria allFileFilters = context.searchConfig.getAllFileFilters(currentScannedPath);
			IterableObjectHelper.iterate(
				IterationConfig.of(
					currentScannedPathAndChildren.getValue()
				).withAction(
					child -> {
						JavaClass javaClass = child.toJavaClass();
						try {
							ClassCriteria.TestContext criteriaTestContext = testClassCriteria(context, javaClass);
							if (criteriaTestContext.getResult()) {
								addToContext(
									context, criteriaTestContext, currentScannedAbsolutePath, child, javaClass
								);
							}
						} catch (NullPointerException exc) {
							if (javaClass != null) {
								throw exc;
							}
						}
					}
				).parallelIf(
					allFileFilters.getMinimumCollectionSizeForParallelIterationPredicate() != null ?
						allFileFilters.getMinimumCollectionSizeForParallelIterationPredicate()::test :
						null
				).withPriority(
					allFileFilters.getPriority()
				)
			);
		}


		ClassCriteria.TestContext testClassCriteria(C context, JavaClass javaClass) {
			return context.test(context.loadClass(javaClass.getName()));
		}


		abstract void addToContext(
			C context,
			ClassCriteria.TestContext criteriaTestContext,
			String basePath,
			FileSystemItem currentIteratedFile,
			JavaClass javaClass
		);

		boolean register(SearchResult<I> searchResult) {
			searchResults.add(searchResult);
			return true;
		}

		boolean unregister(SearchResult<I> searchResult) {
			searchResults.remove(searchResult);
			return true;
		}

		/**
		 * Closes all the search results of this hunter that are still open.
		 */
		public synchronized void closeSearchResults() {
			Collection<SearchResult<I>> searchResults = this.searchResults;
			if (searchResults != null) {
				Iterator<SearchResult<I>> searchResultsIterator = searchResults.iterator();
				while(searchResultsIterator.hasNext()) {
					SearchResult<I> searchResult = searchResultsIterator.next();
					searchResult.close();
				}
			}
		}

		@Override
		public void close() {
			checkAndUnregister(config);
			pathHelper = null;
			contextSupplier = null;
			config = null;
			closeSearchResults();
			defaultPathScannerClassLoaderManager.close();
			defaultPathScannerClassLoaderManager = null;
			this.searchResults = null;
		}
	}
}