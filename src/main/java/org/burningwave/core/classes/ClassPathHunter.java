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

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.burningwave.core.assembler.ComponentSupplier;
import org.burningwave.core.io.FileSystemItem;
import org.burningwave.core.io.PathHelper;

/**
 * A hunter that searches the paths set in a {@link SearchConfig} for the classes that match a {@link ClassCriteria} and
 * returns the class paths that contain them, that is the folders and archives in whose root the package folders of the
 * classes start. For example, it finds the class paths to pass to a compiler:
 * <pre>{@code
 * try (ClassPathHunter.SearchResult result = componentSupplier.getClassPathHunter().findBy(
 *     SearchConfig.byCriteria(ClassCriteria.create().className("org.example.Service"::equals))
 * )) {
 *     Collection<FileSystemItem> classPaths = result.getClassPaths();
 * }
 * }</pre>
 * The class path hunter is supplied by {@link org.burningwave.core.assembler.ComponentSupplier#getClassPathHunter()}.
 */
public interface ClassPathHunter extends ClassPathScanner<Collection<Class<?>>, ClassPathHunter.SearchResult> {

	/**
	 * The configuration of the class path hunter.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the class path hunter.
		 */
		public static abstract class Key {

			/**
			 * The prefix of the keys of the configuration properties of the class path hunter.
			 */
			public final static String NAME_IN_CONFIG_PROPERTIES = "class-path-hunter";
			/**
			 * The key of the property that sets the default path scanner class loader of the class path hunter, which
			 * loads the classes found: its value can be a function that receives the component supplier and returns the
			 * class loader, or the source code that returns it. By default it is the {@link PathScannerClassLoader} of
			 * the component container.
			 */
			public final static String DEFAULT_PATH_SCANNER_CLASS_LOADER = NAME_IN_CONFIG_PROPERTIES + ".default-path-scanner-class-loader";
			/**
			 * The key of the property that sets how the class path hunter recognizes the class files when the search
			 * configuration has no file filter, by default the value of the
			 * {@link ClassPathScanner.Configuration.Key#DEFAULT_CHECK_FILE_OPTIONS} property.
			 */
			public final static String PATH_SCANNER_CLASS_LOADER_SEARCH_CONFIG_CHECK_FILE_OPTIONS = NAME_IN_CONFIG_PROPERTIES + ".new-isolated-path-scanner-class-loader.search-config.check-file-option";

		}

		/**
		 * The default values of the configuration properties of the class path hunter.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_IMPORTS_SUFFIX,
				"${"+ CodeExecutor.Configuration.Key.COMMON_IMPORTS + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${"+ Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + "." + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_KEY +".additional-imports}" + IterableObjectHelper.getDefaultValuesSeparator() +
				PathScannerClassLoader.class.getName() + IterableObjectHelper.getDefaultValuesSeparator()
			);
			defaultValues.put(Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_NAME_SUFFIX, ClassHunter.class.getPackage().getName() + ".DefaultPathScannerClassLoaderRetrieverForClassHunter");
			//DEFAULT_VALUES.put(Key.PARENT_CLASS_LOADER_FOR_PATH_SCANNER_CLASS_LOADER, "Thread.currentThread().getContextClassLoader()");
			defaultValues.put(
				Key.DEFAULT_PATH_SCANNER_CLASS_LOADER,
				(Function<ComponentSupplier, ClassLoader>)(componentSupplier) ->
					componentSupplier.getPathScannerClassLoader()
			);
			defaultValues.put(
				Key.PATH_SCANNER_CLASS_LOADER_SEARCH_CONFIG_CHECK_FILE_OPTIONS,
				"${" + ClassPathScanner.Configuration.Key.DEFAULT_CHECK_FILE_OPTIONS + "}"
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	/**
	 * Creates a class path hunter. Usually it is not called directly: the class path hunter is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getClassPathHunter()}.
	 *
	 * @param pathHelper the path helper used to resolve the paths to scan
	 * @param defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier the default path scanner class
	 * loader, or a supplier of it
	 * @param config the configuration of the class path hunter
	 * @return the new class path hunter
	 */
	public static ClassPathHunter create(
		PathHelper pathHelper,
		Object defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier,
		Map<?, ?> config
	) {
		return new ClassPathHunterImpl(
			pathHelper,
			defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier,
			config
		);
	}

	/**
	 * The result of a search of the class path hunter: the class paths that contain the classes found. It must be
	 * closed when it is no longer needed.
	 */
	public static class SearchResult extends org.burningwave.core.classes.SearchResult<Collection<Class<?>>> {
		Collection<FileSystemItem> classPaths;

		SearchResult(ClassPathHunterImpl.SearchContext context) {
			super(context);
		}

		/**
		 * Returns the class paths that contain at least one of the classes found that matches a class criteria.
		 *
		 * @param criteria the class criteria
		 * @return the class paths found
		 */
		public Collection<FileSystemItem> getClassPaths(ClassCriteria criteria) {
			ClassCriteria criteriaCopy = criteria.createCopy().init(
				context.getSearchConfig().getClassCriteria().getClassSupplier(),
				context.getSearchConfig().getClassCriteria().getByteCodeSupplier()
			);
			Optional.ofNullable(context.getSearchConfig().getClassCriteria().getClassesToBeUploaded()).ifPresent(classesToBeUploaded -> criteriaCopy.useClasses(classesToBeUploaded));
			Map<String, Collection<Class<?>>> itemsFound = new HashMap<>();
			getItemsFoundFlatMap().forEach((path, classColl) -> {
				for (Class<?> cls : classColl) {
					if (criteriaCopy.testWithFalseResultForNullEntityOrTrueResultForNullPredicate(cls).getResult()) {
						itemsFound.put(path, classColl);
						break;
					}
				}
			});
			criteriaCopy.close();
			return itemsFound.keySet().stream().map(absolutePath -> FileSystemItem.ofPath(absolutePath)).collect(Collectors.toCollection(HashSet::new));
		}

		/**
		 * Returns the class paths that contain the classes found.
		 *
		 * @return the class paths found
		 */
		public Collection<FileSystemItem> getClassPaths() {
			if (classPaths == null) {
				Map<String, Collection<Class<?>>> itemsFoundFlatMaps = context.getItemsFoundFlatMap();
				synchronized (itemsFoundFlatMaps) {
					if (classPaths == null) {
						classPaths = itemsFoundFlatMaps.keySet().stream().map(path ->
							FileSystemItem.ofPath(path)
						).collect(
							Collectors.toCollection(
								HashSet::new
							)
						);
					}
				}
			}
			return classPaths;
		}

		@Override
		public void close() {
			classPaths = null;
			super.close();
		}
	}

}