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

import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.burningwave.core.assembler.ComponentSupplier;
import org.burningwave.core.io.PathHelper;

/**
 * A hunter that searches the paths set in a {@link SearchConfig} for the classes that match a {@link ClassCriteria} and
 * returns their byte code, as {@link JavaClass} objects. The classes are loaded only to test them against the criteria,
 * through a {@link PathScannerClassLoader}.
 * <p>
 * The byte code hunter is supplied by {@link org.burningwave.core.assembler.ComponentSupplier#getByteCodeHunter()}.
 */
public interface ByteCodeHunter extends ClassPathScanner<JavaClass, ByteCodeHunter.SearchResult> {

	/**
	 * The configuration of the byte code hunter.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the byte code hunter.
		 */
		public static abstract class Key {

			/**
			 * The prefix of the keys of the configuration properties of the byte code hunter.
			 */
			public final static String NAME_IN_CONFIG_PROPERTIES = "byte-code-hunter";
			/**
			 * The key of the property that sets the default path scanner class loader of the byte code hunter, which
			 * loads the classes found: its value can be a function that receives the component supplier and returns the
			 * class loader, or the source code that returns it. By default it is the {@link PathScannerClassLoader} of
			 * the component container.
			 */
			public final static String DEFAULT_PATH_SCANNER_CLASS_LOADER = NAME_IN_CONFIG_PROPERTIES + ".default-path-scanner-class-loader";
			/**
			 * The key of the property that sets how the byte code hunter recognizes the class files when the search
			 * configuration has no file filter, by default the value of the
			 * {@link ClassPathScanner.Configuration.Key#DEFAULT_CHECK_FILE_OPTIONS} property.
			 */
			public final static String PATH_SCANNER_CLASS_LOADER_SEARCH_CONFIG_CHECK_FILE_OPTIONS = NAME_IN_CONFIG_PROPERTIES + ".new-isolated-path-scanner-class-loader.search-config.check-file-option";

		}

		/**
		 * The default values of the configuration properties of the byte code hunter.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_IMPORTS_SUFFIX,
				"${"+ CodeExecutor.Configuration.Key.COMMON_IMPORTS + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${"+ Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER + "." + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_KEY + ".additional-imports}" + IterableObjectHelper.getDefaultValuesSeparator() +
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
	 * Creates a byte code hunter. Usually it is not called directly: the byte code hunter is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getByteCodeHunter()}.
	 *
	 * @param pathHelper the path helper used to resolve the paths to scan
	 * @param defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier the default path scanner class
	 * loader, or a supplier of it
	 * @param config the configuration of the byte code hunter
	 * @return the new byte code hunter
	 */
	public static ByteCodeHunter create(
		PathHelper pathHelper,
		Object defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier,
		Map<?, ?> config
	) {
		return new ByteCodeHunterImpl(
			pathHelper,
			defaultPathScannerClassLoaderOrDefaultPathScannerClassLoaderSupplier,
			config
		);
	}

	/**
	 * The result of a search of the byte code hunter: the byte code of the classes found. It must be closed when it is
	 * no longer needed.
	 */
	public static class SearchResult extends org.burningwave.core.classes.SearchResult<JavaClass> {

		SearchResult(SearchContext<JavaClass> context) {
			super(context);
		}

		/**
		 * Returns the byte code of the classes found.
		 *
		 * @return the classes found, as {@link JavaClass} objects
		 */
		public Collection<JavaClass> getClasses() {
			return context.getItemsFound();
		}

		/**
		 * Returns the byte code of the classes found, mapped by the absolute path of their class file.
		 *
		 * @return the classes found, mapped by the absolute path of their class file
		 */
		public Map<String, JavaClass> getClassesFlatMap() {
			return context.getItemsFoundFlatMap();
		}

		/**
		 * Returns the byte code of the classes found, mapped by the name of the class.
		 *
		 * @return the byte code of the classes found, mapped by class name
		 */
		public Map<String, ByteBuffer> getByteCodesFlatMap() {
			return getClassesFlatMap().entrySet().stream().collect(
				Collectors.toMap(e ->
					e.getValue().getName(), e -> e.getValue().getByteCode())
			);
		}
	}
}
