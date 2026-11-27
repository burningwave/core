/*
 *This file is part of Burningwave Core.
 *
 * Author: Roberto Gentili
 *
 * Hosted at: h*ttps://github.com/burningwave/core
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
import static org.burningwave.core.assembler.StaticComponentContainer.Resources;

import java.util.AbstractMap;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.burningwave.core.Closeable;
import org.burningwave.core.classes.SearchContext.InitContext;
import org.burningwave.core.io.FileSystemItem;
import org.burningwave.core.io.FileSystemItem.Criteria;
import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;


/**
 * The configuration of a search of a hunter: the paths to scan, the {@link ClassCriteria} that selects the classes, the
 * class loader that loads them and how the paths are scanned. For example:
 * <pre>{@code
 * SearchConfig searchConfig = SearchConfig.forPaths(
 *     componentSupplier.getPathHelper().getMainClassPaths()
 * ).by(
 *     ClassCriteria.create().allThoseThatMatch(cls -> cls.getPackage() != null)
 * ).useNewIsolatedClassLoader();
 * }</pre>
 * By default the configuration scans all the nested children of the paths, including the content of the archives,
 * selects all the classes and loads them through the default path scanner class loader of the hunter; if no path is
 * set, the hunter scans the paths of the
 * {@link ClassPathScanner.Configuration.Key#DEFAULT_SEARCH_CONFIG_PATHS default group}. The search runs in the calling
 * thread. The configuration methods return this configuration, so that they can be chained.
 */
@SuppressWarnings({"resource", "unchecked"})
public class SearchConfig implements Closeable {

	private final static BiFunction<Throwable, FileSystemItem[], Boolean> exceptionThrowerForFileFilter;


	Function<ClassLoader, Map.Entry<ClassLoader, Collection<FileSystemItem>>> pathsSupplier;
	Function<FileSystemItem, FileSystemItem.Find> findFunctionSupplier;
	Predicate<FileSystemItem> refreshPathIf;

	Boolean fileFiltersExtenallySet;
	Function<FileSystemItem, FileSystemItem.Criteria> fileFilterSupplier;
	Function<FileSystemItem, FileSystemItem.Criteria> additionalFileFilterSupplier;
	ClassCriteria classCriteria;

	Supplier<Collection<FileSystemItem>> pathsRetriever;
	SearchContext<?> searchContext;

	boolean useDefaultPathScannerClassLoader;
	boolean useDefaultPathScannerClassLoaderAsParent;
	ClassLoader parentClassLoaderForPathScannerClassLoader;
	PathScannerClassLoader pathScannerClassLoader;
	Predicate<Collection<?>> minimumCollectionSizeForParallelIterationPredicate;

	BiFunction<Throwable, FileSystemItem[], Boolean> fileFilterExceptionHandler;

	boolean waitForSearchEnding;
	Integer priority;
	boolean optimizePaths;

	static {
		exceptionThrowerForFileFilter = (exception, childAndParent) -> {
			ManagedLoggerRepository.logError(SearchConfig.class::getName, "Could not scan " + childAndParent[0].getAbsolutePath(), exception);
			return IterableObjectHelper.terminateIteration();
		};
	}

	SearchConfig() {
		pathsSupplier = classLoader -> {
			return new AbstractMap.SimpleEntry<>(classLoader, ConcurrentHashMap.newKeySet());
		};
		useDefaultPathScannerClassLoader(true);
		waitForSearchEnding = true;
		classCriteria = ClassCriteria.create();
		findFunctionSupplier = fileSystemItem -> FileSystemItem.Find.IN_ALL_CHILDREN;
	}

	/**
	 * Creates a search configuration without paths, so the hunter scans the paths of the
	 * {@link ClassPathScanner.Configuration.Key#DEFAULT_SEARCH_CONFIG_PATHS default group}.
	 *
	 * @return the new search configuration
	 */
	public static SearchConfig create() {
		return new SearchConfig();
	}

	/**
	 * Creates a search configuration for the paths, such as folders and archives, in the collections.
	 *
	 * @param pathsColl the collections of absolute paths
	 * @return the new search configuration
	 */
	@SafeVarargs
	public static SearchConfig forPaths(Collection<String>... pathsColl) {
		return new SearchConfig().addPaths(pathsColl);
	}

	/**
	 * Creates a search configuration for the folders and archives in the collections.
	 *
	 * @param pathsColl the collections of folders and archives
	 * @return the new search configuration
	 */
	@SafeVarargs
	public static SearchConfig forFileSystemItems(Collection<FileSystemItem>... pathsColl) {
		return new SearchConfig().addFileSystemItems(pathsColl);
	}

	/**
	 * Creates a search configuration for paths such as folders and archives.
	 *
	 * @param paths the absolute paths
	 * @return the new search configuration
	 */
	@SafeVarargs
	public static SearchConfig forPaths(String... paths) {
		return SearchConfig.forPaths((Collection<String>)Stream.of(paths).collect(Collectors.toCollection(HashSet::new)));
	}
	/**
	 * Creates a search configuration for resources, such as the folder of a package, found through the class loader of
	 * the search.
	 *
	 * @param paths the paths of the resources, relative to the class paths, such as {@code "org/example"}
	 * @return the new search configuration
	 */
	@SafeVarargs
	public static SearchConfig forResources(String... paths) {
		return forResources(null, paths);
	}

	/**
	 * Creates a search configuration for resources, such as the folder of a package, found through a class loader.
	 *
	 * @param classLoader the class loader that finds the resources, or {@code null} for the class loader of the search
	 * @param paths the paths of the resources, relative to the class paths, such as {@code "org/example"}
	 * @return the new search configuration
	 */
	@SafeVarargs
	public static SearchConfig forResources(ClassLoader classLoader, String... paths) {
		return forResources(classLoader, Arrays.asList(paths));
	}

	/**
	 * Creates a search configuration for the resources in the collections, found through the class loader of the
	 * search.
	 *
	 * @param pathCollections the collections of paths of resources, relative to the class paths
	 * @return the new search configuration
	 */
	@SafeVarargs
	public static SearchConfig forResources(Collection<String>... pathCollections) {
		return forResources(null, pathCollections);
	}

	/**
	 * Creates a search configuration for the resources in the collections, found through a class loader.
	 *
	 * @param classLoader the class loader that finds the resources, or {@code null} for the class loader of the search
	 * @param pathCollections the collections of paths of resources, relative to the class paths
	 * @return the new search configuration
	 */
	@SafeVarargs
	public static SearchConfig forResources(ClassLoader classLoader, Collection<String>... pathCollections) {
		return new SearchConfig().addResources(classLoader, pathCollections);
	}

	/**
	 * Creates a search configuration without paths, so the hunter scans the paths of the
	 * {@link ClassPathScanner.Configuration.Key#DEFAULT_SEARCH_CONFIG_PATHS default group}, that selects the classes
	 * through a class criteria.
	 *
	 * @param classCriteria the class criteria
	 * @return the new search configuration
	 */
	public static SearchConfig byCriteria(ClassCriteria classCriteria) {
		return forPaths(new HashSet<>()).by(classCriteria);
	}


	/**
	 * Sets the class criteria that selects the classes, replacing the previous one.
	 *
	 * @param classCriteria the class criteria
	 * @return this configuration
	 */
	public SearchConfig by(ClassCriteria classCriteria) {
		this.classCriteria = classCriteria;
		return this;
	}

	<I, C extends SearchContext<I>> C init(ClassPathScanner.Abst<I, C, ?> classPathScanner) {
		if (fileFilterSupplier == null) {
			fileFiltersExtenallySet = additionalFileFilterSupplier != null;
			fileFilterSupplier = fileSystemItem -> FileSystemItem.Criteria.forClassTypeFiles(
				IterableObjectHelper.resolveStringValue(
					ResolveConfig.forNamedKey(classPathScanner.getDefaultPathScannerClassLoaderCheckFileOptionsNameInConfigProperties())
					.on(classPathScanner.config)
				)
			);
		} else {
			fileFiltersExtenallySet = Boolean.TRUE;
		}
		PathScannerClassLoader pathScannerClassLoader = this.pathScannerClassLoader;
		PathScannerClassLoader defaultPathScannerClassLoader = classPathScanner.getDefaultPathScannerClassLoader(this);
		if (pathScannerClassLoader == null) {
			if (useDefaultPathScannerClassLoaderAsParent) {
				parentClassLoaderForPathScannerClassLoader = defaultPathScannerClassLoader;
			}
			pathScannerClassLoader = useDefaultPathScannerClassLoader ?
				defaultPathScannerClassLoader :
				PathScannerClassLoader.create(
					parentClassLoaderForPathScannerClassLoader,
					classPathScanner.pathHelper,
					null
				);
		}
		C context = classPathScanner.contextSupplier.apply(
			InitContext.create(
				defaultPathScannerClassLoader,
				pathScannerClassLoader,
				this
			)
		);
		if (classCriteria != null) {
			classCriteria.init(context.pathScannerClassLoader);
		}
		PathScannerClassLoader finalPathScannerClassLoader = pathScannerClassLoader;
		pathsRetriever = () -> {
			Collection<FileSystemItem> pathsToBeScanned = pathsSupplier.apply(finalPathScannerClassLoader).getValue();
			if (pathsToBeScanned.isEmpty()) {
				ManagedLoggerRepository.logInfo(getClass()::getName, "The input paths are not present: the search will be performed on the default configured paths");
				pathsToBeScanned.addAll(classPathScanner.pathHelper.getPaths(ClassPathScanner.Configuration.Key.DEFAULT_SEARCH_CONFIG_PATHS)
					.stream().map(FileSystemItem::ofPath).collect(Collectors.toSet()));
			}
			if (optimizePaths && findFunctionSupplier != FileSystemItem.Find.FunctionSupplier.OF_IN_CHILDREN && !fileFiltersExtenallySet) {
				if (findFunctionSupplier != FileSystemItem.Find.FunctionSupplier.OF_IN_ALL_CHILDREN  &&
					findFunctionSupplier != FileSystemItem.Find.FunctionSupplier.OF_RECURSIVE_IN_CHILDREN) {
					throw new IllegalArgumentException("Could not optimize paths with custom find function supplier");
				}
				classPathScanner.pathHelper.optimizeFileSystemItems(pathsToBeScanned);
			}
			return pathsToBeScanned;
		};
		if (refreshPathIf == null) {
			refreshPathIf = fileSystemItem -> false;
		}
		searchContext = context;
		defaultPathScannerClassLoader.unregister(this, true);
		return context;
	}

	/**
	 * Adds paths to scan, such as folders and archives.
	 *
	 * @param pathColls the collections of absolute paths
	 * @return this configuration
	 */
	@SafeVarargs
	public final SearchConfig addPaths(Collection<String>... pathColls) {
		for (Collection<String> pathColl : pathColls) {
			pathsSupplier = pathsSupplier.andThen(classLoaderAndPaths -> {
				for (String absolutePath : pathColl) {
					try {
						classLoaderAndPaths.getValue().add(FileSystemItem.ofPath(absolutePath));
					} catch (Throwable exc) {
						throw new IllegalArgumentException("One or more of the input paths are incorrect", exc);
					}
				}
				return classLoaderAndPaths;
			});
		}
		return this;
	}

	/**
	 * Adds paths to scan, such as folders and archives.
	 *
	 * @param paths the absolute paths
	 * @return this configuration
	 */
	public SearchConfig addPaths(String... paths) {
		return addPaths(Arrays.asList(paths));
	}

	/**
	 * Adds folders and archives to scan.
	 *
	 * @param pathColls the collections of folders and archives
	 * @return this configuration
	 */
	@SafeVarargs
	public final SearchConfig addFileSystemItems(Collection<FileSystemItem>... pathColls) {
		for (Collection<FileSystemItem> pathColl : pathColls) {
			pathsSupplier = pathsSupplier.andThen(classLoaderAndPaths -> {
				for (FileSystemItem absolutePath : pathColl) {
					if (absolutePath == null) {
						throw new IllegalArgumentException("One of the input resources is null");
					}
					classLoaderAndPaths.getValue().add(absolutePath);
				}
				return classLoaderAndPaths;
			});
		}
		return this;
	}

	/**
	 * Adds folders and archives to scan.
	 *
	 * @param paths the folders and archives
	 * @return this configuration
	 */
	@SafeVarargs
	public final SearchConfig addFileSystemItems(FileSystemItem... paths) {
		return addFileSystemItems(Arrays.asList(paths));
	}

	/**
	 * Adds resources to scan, such as the folder of a package, found through a class loader. If none of the resources
	 * is found, the search throws an {@link IllegalArgumentException}.
	 *
	 * @param classLoader the class loader that finds the resources, or {@code null} for the class loader of the search
	 * @param pathColls the collections of paths of resources, relative to the class paths
	 * @return this configuration
	 */
	@SafeVarargs
	public final SearchConfig addResources(ClassLoader classLoader, Collection<String>... pathColls) {
		for (Collection<String> pathColl : pathColls) {
			pathsSupplier = pathsSupplier.andThen(classLoaderAndPaths -> {
				Collection<FileSystemItem> resources = Resources.getAsFileSystemItems(
					classLoader != null? classLoader : classLoaderAndPaths.getKey(),
					pathColl
				);
				if (resources.isEmpty()) {
					throw new IllegalArgumentException("One or more of the input resources are incorrect");
				}
				classLoaderAndPaths.getValue().addAll(resources	);
				return classLoaderAndPaths;
			});
		}
		return this;
	}

	/**
	 * Adds resources to scan, such as the folder of a package, found through a class loader.
	 *
	 * @param classLoader the class loader that finds the resources, or {@code null} for the class loader of the search
	 * @param paths the paths of the resources, relative to the class paths
	 * @return this configuration
	 */
	@SafeVarargs
	public final SearchConfig addResources(ClassLoader classLoader, String... paths) {
		return addResources(classLoader, Arrays.asList(paths));
	}

	/**
	 * Adds resources to scan, such as the folder of a package, found through the class loader of the search.
	 *
	 * @param paths the paths of the resources, relative to the class paths
	 * @return this configuration
	 */
	@SafeVarargs
	public final SearchConfig addResources(String... paths) {
		return addResources(Arrays.asList(paths));
	}

	/**
	 * Adds resources to scan, such as the folder of a package, found through the class loader of the search.
	 *
	 * @param pathCollections the collections of paths of resources, relative to the class paths
	 * @return this configuration
	 */
	@SafeVarargs
	public final SearchConfig addResources(Collection<String>... pathCollections) {
		return addResources(null, pathCollections);
	}

	/**
	 * Sets the priority of the threads that execute the search, by default the one of the calling thread.
	 *
	 * @param priority the thread priority, or {@code null} for the priority of the calling thread
	 * @return this configuration
	 */
	public SearchConfig withPriority(Integer priority) {
		this.priority = priority;
		return this;
	}

	/**
	 * Sets whether the search runs in the calling thread, which waits for its end, or in a background task: in that
	 * case use {@link SearchResult#waitForSearchEnding()} to wait for it. It is {@code true} by default.
	 *
	 * @param waitForSearchEnding {@code true} to run the search in the calling thread
	 * @return this configuration
	 */
	public SearchConfig waitForSearchEnding(boolean waitForSearchEnding) {
		this.waitForSearchEnding = waitForSearchEnding;
		return this;
	}

	/**
	 * Makes the search scan again the paths that match a predicate, to find the classes added to them after a previous
	 * scan, instead of relying on the scans cached by the path scanner class loader.
	 *
	 * @param refreshIf the predicate that selects the paths to scan again
	 * @return this configuration
	 */
	public SearchConfig checkForAddedClassesForAllPathThat(Predicate<FileSystemItem> refreshIf) {
		if (refreshPathIf == null) {
			refreshPathIf = refreshIf;
		} else {
			refreshPathIf = refreshPathIf.or(refreshIf);
		}
		return this;
	}

	/**
	 * Makes the search scan again all the paths, to find the classes added to them after a previous scan, instead of
	 * relying on the scans cached by the path scanner class loader.
	 *
	 * @return this configuration
	 */
	public SearchConfig checkForAddedClasses() {
		this.refreshPathIf = FileSystemItem -> true;
		return this;
	}

	/**
	 * Sets whether the paths contained in other paths of the search are removed, so that they are not scanned twice.
	 * The paths are optimized only if the configuration has no file filters and its find mode has been set through
	 * {@link #findInAllChildren()} or {@link #findRecursiveInChildren()}. With file filters, or with
	 * {@link #findInChildren()}, they are not optimized; without file filters and with the other find modes, the
	 * default one included, the search throws an {@link IllegalArgumentException}.
	 *
	 * @param flag {@code true} to remove the paths contained in other paths
	 * @return this configuration
	 */
	public SearchConfig optimizePaths(boolean flag) {
		this.optimizePaths = flag;
		return this;
	}

	/**
	 * Sets the function that chooses, for each path to scan, how its children are searched.
	 *
	 * @param findInFunction the function that returns the find mode for a path
	 * @return this configuration
	 */
	public SearchConfig setFindFunction(Function<FileSystemItem, FileSystemItem.Find> findInFunction) {
		this.findFunctionSupplier = findInFunction;
		return this;
	}

	/**
	 * Makes the search look only in the direct children of each path.
	 *
	 * @return this configuration
	 */
	public SearchConfig findInChildren() {
		findFunctionSupplier = FileSystemItem.Find.FunctionSupplier.OF_IN_CHILDREN;
		return this;
	}

	/**
	 * Makes the search look in the children of each path and, recursively, in their children.
	 *
	 * @return this configuration
	 */
	public SearchConfig findRecursiveInChildren() {
		findFunctionSupplier = FileSystemItem.Find.FunctionSupplier.OF_RECURSIVE_IN_CHILDREN;
		return this;
	}

	/**
	 * Makes the search look in all the nested children of each path, which is the default.
	 *
	 * @return this configuration
	 */
	public SearchConfig findInAllChildren() {
		findFunctionSupplier = FileSystemItem.Find.FunctionSupplier.OF_IN_ALL_CHILDREN;
		return this;
	}

	/**
	 * Makes the search stop, for each path, at the first nested child that passes the file filters.
	 *
	 * @return this configuration
	 */
	public SearchConfig findFirstInAllChildren() {
		findFunctionSupplier = FileSystemItem.Find.FunctionSupplier.OF_FIRST_IN_ALL_CHILDREN;
		return this;
	}

	/**
	 * Makes the search stop, for each path, at the first direct child that passes the file filters.
	 *
	 * @return this configuration
	 */
	public SearchConfig findFirstInChildren() {
		findFunctionSupplier = FileSystemItem.Find.FunctionSupplier.OF_FIRST_IN_CHILDREN;
		return this;
	}

	/**
	 * Sets the function that returns, for each path to scan, the filter of the files to consider, replacing the default
	 * filter of the class files.
	 *
	 * @param filterSupplier the function that returns the file filter for a path
	 * @return this configuration
	 */
	public SearchConfig setFileFilter(Function<FileSystemItem, FileSystemItem.Criteria> filterSupplier) {
		this.fileFilterSupplier = filterSupplier;
		return this;
	}

	/**
	 * Sets the filter of the files to consider, replacing the default filter of the class files.
	 *
	 * @param filter the file filter
	 * @return this configuration
	 */
	public SearchConfig setFileFilter(FileSystemItem.Criteria filter) {
		this.fileFilterSupplier = fileSystemItem -> filter;
		return this;
	}

	/**
	 * Adds a function that returns, for each path to scan, a filter that the files must also pass.
	 *
	 * @param filterSupplier the function that returns the additional file filter for a path
	 * @return this configuration
	 */
	public SearchConfig addFileFilter(Function<FileSystemItem, FileSystemItem.Criteria> filterSupplier) {
		if (additionalFileFilterSupplier == null) {
			additionalFileFilterSupplier = filterSupplier;
			return this;
		}
		Function<FileSystemItem, FileSystemItem.Criteria> previousAdditionalFileFilterSupplier = additionalFileFilterSupplier;
		additionalFileFilterSupplier = fileSystemItem -> previousAdditionalFileFilterSupplier.apply(fileSystemItem).and(filterSupplier.apply(fileSystemItem));
		return this;
	}

	/**
	 * Adds a filter that the files must also pass.
	 *
	 * @param filter the additional file filter
	 * @return this configuration
	 */
	public SearchConfig addFileFilter(FileSystemItem.Criteria filter) {
		if (additionalFileFilterSupplier == null) {
			additionalFileFilterSupplier = fileSystemItem -> filter;
			return this;
		}
		Function<FileSystemItem, FileSystemItem.Criteria> previousAdditionalFileFilterSupplier = additionalFileFilterSupplier;
		additionalFileFilterSupplier = fileSystemItem -> previousAdditionalFileFilterSupplier.apply(fileSystemItem).and(filter);
		return this;
	}

	/**
	 * Sets the handler of the exceptions thrown while the files are filtered. Without a handler the exception is logged
	 * and the file is skipped.
	 *
	 * @param fileFilterExceptionHandler the handler, which receives the exception and the file with its parent and
	 * returns the result of the filter; {@code null} for a handler that logs the exception and stops the scan
	 * @return this configuration
	 */
	public SearchConfig withExceptionHandlerForFileFilter(BiFunction<Throwable, FileSystemItem[], Boolean> fileFilterExceptionHandler) {
		if (fileFilterExceptionHandler != null) {
			this.fileFilterExceptionHandler = fileFilterExceptionHandler;
		} else {
			this.fileFilterExceptionHandler = exceptionThrowerForFileFilter;
		}
		return this;
	}

	/**
	 * Sets the minimum number of paths, or of files, from which they are scanned in parallel.
	 *
	 * @param value the minimum size of the collections iterated in parallel
	 * @return this configuration
	 */
	public SearchConfig setMinimumCollectionSizeForParallelIteration(int value) {
		this.minimumCollectionSizeForParallelIterationPredicate = collection -> collection.size() >= value;
		return this;
	}

	/**
	 * Makes the search load the classes through a given path scanner class loader.
	 *
	 * @param classLoader the path scanner class loader: if it is {@code null}, this method throws an {@link Exception},
	 * even though it does not declare it
	 * @return this configuration
	 */
	public SearchConfig useClassLoader(PathScannerClassLoader classLoader) {
		if (classLoader == null)  {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Class loader could not be null");
		}
		useDefaultPathScannerClassLoader = false;
		useDefaultPathScannerClassLoaderAsParent = false;
		parentClassLoaderForPathScannerClassLoader = null;
		pathScannerClassLoader = classLoader;
		return this;
	}

	/**
	 * Sets whether the search loads the classes through the default path scanner class loader of the hunter, which is
	 * the default, or through a new path scanner class loader whose parent is the default one.
	 *
	 * @param value {@code true} to use the default path scanner class loader
	 * @return this configuration
	 */
	public SearchConfig useDefaultPathScannerClassLoader(boolean value) {
		useDefaultPathScannerClassLoader = value;
		useDefaultPathScannerClassLoaderAsParent = !useDefaultPathScannerClassLoader;
		parentClassLoaderForPathScannerClassLoader = null;
		pathScannerClassLoader = null;
		return this;
	}

	/**
	 * Makes the search load the classes through a new path scanner class loader with the given parent.
	 *
	 * @param classLoader the parent class loader: if it is {@code null}, this method throws an {@link Exception}, even
	 * though it does not declare it
	 * @return this configuration
	 */
	public SearchConfig useAsParentClassLoader(ClassLoader classLoader) {
		if (classLoader == null)  {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Parent class loader could not be null");
		}
		useDefaultPathScannerClassLoader = false;
		useDefaultPathScannerClassLoaderAsParent = false;
		parentClassLoaderForPathScannerClassLoader = classLoader;
		pathScannerClassLoader = null;
		return this;
	}

	/**
	 * Sets whether the search loads the classes through a new path scanner class loader whose parent is the default
	 * path scanner class loader of the hunter, or through the default one.
	 *
	 * @param value {@code true} to use a new path scanner class loader child of the default one
	 * @return this configuration
	 */
	public SearchConfig useDefaultPathScannerClassLoaderAsParent(boolean value) {
		useDefaultPathScannerClassLoaderAsParent = value;
		useDefaultPathScannerClassLoader = !useDefaultPathScannerClassLoaderAsParent;
		parentClassLoaderForPathScannerClassLoader = null;
		pathScannerClassLoader = null;
		return this;
	}

	/**
	 * Makes the search load the classes through a new path scanner class loader without parent, isolated from the class
	 * loaders of the application.
	 *
	 * @return this configuration
	 */
	public SearchConfig useNewIsolatedClassLoader() {
		useDefaultPathScannerClassLoaderAsParent = false;
		useDefaultPathScannerClassLoader = false;
		parentClassLoaderForPathScannerClassLoader = null;
		pathScannerClassLoader = null;
		return this;
	}

	ClassCriteria getClassCriteria() {
		return this.classCriteria;
	}

	Collection<FileSystemItem> getPathsToBeScanned() {
		return pathsRetriever.get();
	}

	BiFunction<FileSystemItem, Criteria, Collection<FileSystemItem>> getFindFunction(FileSystemItem fileSystemItem) {
		return findFunctionSupplier.apply(fileSystemItem);
	}

	Predicate<FileSystemItem> getRefreshPathIf() {
		return this.refreshPathIf;
	}

	FileSystemItem.Criteria getAllFileFilters(FileSystemItem currentScannedPath){
		FileSystemItem.Criteria fileFilter = null;
		if (additionalFileFilterSupplier != null) {
			fileFilter = fileFilterSupplier.apply(currentScannedPath).and(additionalFileFilterSupplier.apply(currentScannedPath));
		} else {
			fileFilter = fileFilterSupplier.apply(currentScannedPath);
		}
		if (fileFilter.getMinimumCollectionSizeForParallelIterationPredicate() == null) {
			fileFilter.setMinimumCollectionSizeForParallelIteration(
				this.minimumCollectionSizeForParallelIterationPredicate
			);
		}
		if (fileFilter.getPriority() == null) {
			fileFilter.withPriority(this.priority);
		}
		if (fileFilter.getExceptionHandler() == null) {
			if (this.fileFilterExceptionHandler != null) {
				fileFilter.setExceptionHandler(this.fileFilterExceptionHandler);
			} else {
				fileFilter.enableDefaultExceptionHandler();
			}
		}
		return fileFilter;
	}

	Predicate<Collection<?>> getMinimumCollectionSizeForParallelIterationPredicate() {
		return minimumCollectionSizeForParallelIterationPredicate;
	}

	boolean isFileFilterExternallySet() {
		return fileFiltersExtenallySet;
	}


	boolean isInitialized() {
		return pathsRetriever != null && searchContext != null;
	}

	<I, C extends SearchContext<I>> C getSearchContext() {
		return (C)searchContext;
	}

	/**
	 * Copies this configuration into another one: the class criteria is copied too.
	 *
	 * @param destConfig the configuration to overwrite
	 * @return the configuration passed
	 */
	public SearchConfig copyTo(SearchConfig destConfig) {
		destConfig.classCriteria = this.classCriteria.createCopy();
		destConfig.pathsRetriever = this.pathsRetriever;
		destConfig.findFunctionSupplier = this.findFunctionSupplier;
		destConfig.refreshPathIf = this.refreshPathIf;
		destConfig.fileFilterSupplier = this.fileFilterSupplier;
		destConfig.additionalFileFilterSupplier = this.additionalFileFilterSupplier;
		destConfig.pathsSupplier = this.pathsSupplier;
		destConfig.optimizePaths = this.optimizePaths;
		destConfig.useDefaultPathScannerClassLoader = this.useDefaultPathScannerClassLoader;
		destConfig.parentClassLoaderForPathScannerClassLoader = this.parentClassLoaderForPathScannerClassLoader;
		destConfig.pathScannerClassLoader = this.pathScannerClassLoader;
		destConfig.useDefaultPathScannerClassLoaderAsParent = this.useDefaultPathScannerClassLoaderAsParent;
		destConfig.waitForSearchEnding = this.waitForSearchEnding;
		destConfig.priority = this.priority;
		destConfig.minimumCollectionSizeForParallelIterationPredicate = this.minimumCollectionSizeForParallelIterationPredicate;
		destConfig.fileFilterExceptionHandler = this.fileFilterExceptionHandler;
		return destConfig;
	}

	/**
	 * Creates a copy of this configuration.
	 *
	 * @return the copy
	 */
	public SearchConfig createCopy() {
		return copyTo(new SearchConfig());
	}

	/**
	 * Releases the resources of this configuration, its class criteria included.
	 */
	@Override
	public void close() {
		this.classCriteria.close();
		pathsRetriever = null;
		findFunctionSupplier = null;
		refreshPathIf = null;
		fileFilterSupplier = null;
		additionalFileFilterSupplier = null;
		pathsSupplier = null;
		parentClassLoaderForPathScannerClassLoader = null;
		pathScannerClassLoader = null;
		priority = null;
		minimumCollectionSizeForParallelIterationPredicate = null;
		fileFilterExceptionHandler = null;
	}
}
