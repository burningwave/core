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

import static org.burningwave.core.assembler.StaticComponentContainer.Strings;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.burningwave.core.io.FileSystemItem;

/**
 * Finds, in a set of class repositories such as folders, archives and jmod files, the class paths that contain some
 * classes, for example the classes imported by some sources, so that they can be passed to a compiler or added to a
 * class loader.
 * <p>
 * The {@code compute} methods return a map from each class path found to a class path that can be used as it is: the
 * same path for folders and archives, or a copy extracted to a temporary folder for the folders and archives contained
 * in another archive. The class path helper is supplied by
 * {@link org.burningwave.core.assembler.ComponentSupplier#getClassPathHelper()}.
 */
public interface ClassPathHelper {

	/**
	 * The configuration of the class path helper.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the class path helper.
		 */
		public static abstract class Key {

			/**
			 * The key of the property that sets how the class path helper recognizes the class files, by default the
			 * value of the {@link ClassPathScanner.Configuration.Key#DEFAULT_CHECK_FILE_OPTIONS} property.
			 */
			public static final String CLASS_PATH_HUNTER_SEARCH_CONFIG_CHECK_FILE_OPTIONS = "class-path-helper.class-path-hunter.search-config.check-file-option";

		}

		/**
		 * The default values of the configuration properties of the class path helper.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(
				Key.CLASS_PATH_HUNTER_SEARCH_CONFIG_CHECK_FILE_OPTIONS,
				"${" + ClassPathScanner.Configuration.Key.DEFAULT_CHECK_FILE_OPTIONS + "}"
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	/**
	 * Creates a class path helper. Usually it is not called directly: it is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getClassPathHelper()}.
	 *
	 * @param classPathHunter the class path hunter used by the methods that load the classes
	 * @param config the configuration of the class path helper
	 * @return the new class path helper
	 */
	public static ClassPathHelper create(ClassPathHunter classPathHunter, Map<?, ?> config) {
		return new ClassPathHelperImpl(classPathHunter, config);
	}

	/**
	 * Finds, through the class path hunter, the class paths that contain the classes selected by a search
	 * configuration.
	 *
	 * @param searchConfig the search configuration
	 * @return the supplier of the map from each class path found to the class path to use, which waits for the copies
	 * of the class paths to be extracted
	 */
	public Supplier<Map<String, String>> compute(SearchConfig searchConfig);

	/**
	 * Finds, through the class path hunter, the class paths of some class repositories that contain the classes that
	 * match a class criteria.
	 *
	 * @param input the class repositories and the class criteria
	 * @return the supplier of the map from each class path found to the class path to use, which waits for the copies
	 * of the class paths to be extracted
	 */
	public Supplier<Map<String, String>> compute(Compute.ByClasses.Config input);

	/**
	 * Finds, through the class path hunter, the class paths of some class repositories that contain the classes
	 * imported by some sources, or that match an additional class criteria.
	 *
	 * @param input the sources, the class repositories and the additional class criteria
	 * @return the supplier of the map from each class path found to the class path to use, which waits for the copies
	 * of the class paths to be extracted
	 */
	public Supplier<Map<String, String>> compute(Compute.ByClasses.AndBySourceImportsConfig input);

	/**
	 * Finds the class paths of some class repositories that contain the class files that pass a filter, reading the
	 * class files without loading the classes.
	 *
	 * @param input the class repositories and the file filter
	 * @return the supplier of the map from each class path found to the class path to use, which waits for the copies
	 * of the class paths to be extracted
	 */
	public Supplier<Map<String, String>> compute(Compute.Config input);

	/**
	 * Finds the class paths of some class repositories that contain the classes imported by some sources, or the class
	 * files that pass an additional filter, reading the class files without loading the classes.
	 *
	 * @param input the sources, the class repositories and the additional file filter
	 * @return the supplier of the map from each class path found to the class path to use, which waits for the copies
	 * of the class paths to be extracted
	 */
	public Supplier<Map<String, String>> compute(Compute.BySourceImportsConfig input);

	/**
	 * Finds the class paths of some class repositories that contain a class and the classes that it requires, and adds
	 * them to a class loader, or to the class loader of its hierarchy that already loads the class path of the class. A
	 * {@link PathScannerClassLoader} scans the class paths and loads their byte code.
	 *
	 * @param input the class loader, the class repositories and the names of the classes
	 * @return the class paths added, mapped to the class loader they have been added to
	 */
	public Map<String, ClassLoader> compute(Compute.AndAddToClassLoaderConfig input);

	/**
	 * The inputs of the {@code compute} methods.
	 */
	public static interface Compute {

		/**
		 * The input of {@link ClassPathHelper#compute(Compute.Config)}.
		 */
		public static class Config {

			/**
			 * The class repositories to scan.
			 */
			public Collection<String> classRepositories;
			/**
			 * The predicate that selects the class repositories to scan again, instead of using their cached content.
			 */
			public Predicate<FileSystemItem> pathsToBeRefreshedPredicate;
			/**
			 * The filter of the class files: all of them pass it if it is {@code null}.
			 */
			public Predicate<FileSystemItem> fileFilter;

			Config(Collection<String> classRepositories) {
				this.classRepositories = classRepositories;
			}

			/**
			 * Creates the input for some class repositories.
			 *
			 * @param classRepositories the class repositories to scan
			 * @return the new input
			 * @throws IllegalArgumentException if the class repositories are {@code null}
			 */
			public static Config create(Collection<String> classRepositories) {
				if (classRepositories == null) {
					throw new IllegalArgumentException("No class repository has been provided");
				}
				return new Config(classRepositories);
			}

			/**
			 * Sets the predicate that selects the class repositories to scan again, instead of using their cached
			 * content.
			 *
			 * @param pathsToBeRefreshedPredicate the predicate
			 * @return this input
			 */
			public Config refreshAllPathsThat(Predicate<FileSystemItem> pathsToBeRefreshedPredicate) {
				this.pathsToBeRefreshedPredicate = pathsToBeRefreshedPredicate;
				return this;
			}

			/**
			 * Sets the filter of the class files.
			 *
			 * @param javaClassFilter the filter
			 * @return this input
			 */
			public Config withFileFilter(Predicate<FileSystemItem> javaClassFilter) {
				this.fileFilter = javaClassFilter;
				return this;
			}

		}

		/**
		 * The input of {@link ClassPathHelper#compute(Compute.AndAddToClassLoaderConfig)}.
		 */
		public static class AndAddToClassLoaderConfig {
			/**
			 * The class loader to which the class paths are added.
			 */
			public ClassLoader classLoader;
			/**
			 * The class repositories to scan.
			 */
			public Collection<String> classRepositories;
			/**
			 * The absolute paths of the class repositories to scan again, instead of using their cached content.
			 */
			public Collection<String> pathsToBeRefreshed;
			/**
			 * The name of the class whose class path is searched.
			 */
			public String nameOfTheClassToBeLoaded;
			/**
			 * The names of the classes required by the class to load, whose class paths are searched too.
			 */
			public Collection<String> nameOfTheClassesRequiredByTheClassToBeLoaded;

			AndAddToClassLoaderConfig(ClassLoader classLoader, Collection<String> classRepositories, String nameOfTheClassToBeLoaded) {
				this.classLoader = classLoader;
				this.classRepositories = classRepositories;
				this.nameOfTheClassToBeLoaded = nameOfTheClassToBeLoaded;
			}

			/**
			 * Creates the input for a class.
			 *
			 * @param classLoader the class loader to which the class paths are added
			 * @param classRepositories the class repositories to scan
			 * @param nameOfTheClassToBeLoaded the name of the class whose class path is searched
			 * @return the new input
			 * @throws IllegalArgumentException if an argument is {@code null} or the class name is empty
			 */
			public static AndAddToClassLoaderConfig create(
				ClassLoader classLoader, Collection<String> classRepositories, String nameOfTheClassToBeLoaded
			) {
				if (classLoader == null) {
					throw new IllegalArgumentException("No class loader has been provided");
				}
				if (classRepositories == null) {
					throw new IllegalArgumentException("No class repository has been provided");
				}
				if (Strings.isEmpty(nameOfTheClassToBeLoaded)) {
					throw new IllegalArgumentException("No class name to be found has been provided");
				}
				return new AndAddToClassLoaderConfig(classLoader, classRepositories, nameOfTheClassToBeLoaded);
			}

			/**
			 * Sets the names of the classes required by the class to load, whose class paths are searched too.
			 *
			 * @param nameOfTheClassesRequiredByTheClassToBeLoaded the names of the classes
			 * @return this input
			 */
			public AndAddToClassLoaderConfig setClassesRequiredByTheClassToBeLoaded(Collection<String> nameOfTheClassesRequiredByTheClassToBeLoaded) {
				this.nameOfTheClassesRequiredByTheClassToBeLoaded = nameOfTheClassesRequiredByTheClassToBeLoaded;
				return this;
			}

			/**
			 * Sets the absolute paths of the class repositories to scan again, instead of using their cached content.
			 *
			 * @param pathsToBeRefreshed the absolute paths
			 * @return this input
			 */
			public AndAddToClassLoaderConfig refreshPaths(Collection<String> pathsToBeRefreshed) {
				this.pathsToBeRefreshed = pathsToBeRefreshed;
				return this;
			}

		}

		/**
		 * The input of {@link ClassPathHelper#compute(Compute.BySourceImportsConfig)}.
		 */
		public static class BySourceImportsConfig {
			/**
			 * The sources whose imported classes are searched.
			 */
			public Collection<String> sources;
			/**
			 * The class repositories to scan.
			 */
			public Collection<String> classRepositories;
			/**
			 * The predicate that selects the class repositories to scan again, instead of using their cached content.
			 */
			public Predicate<FileSystemItem> pathsToBeRefreshedPredicate;
			/**
			 * A filter of the class files whose class paths are searched too.
			 */
			public Predicate<FileSystemItem> additionalFileFilter;

			BySourceImportsConfig(Collection<String> sources, Collection<String> classRepositories) {
				this.sources = sources;
				this.classRepositories = classRepositories;
			}

			/**
			 * Creates the input for some sources.
			 *
			 * @param sources the sources whose imported classes are searched
			 * @param classRepositories the class repositories to scan
			 * @return the new input
			 * @throws IllegalArgumentException if an argument is {@code null}
			 */
			public static BySourceImportsConfig create(
				Collection<String>sources, Collection<String> classRepositories
			) {
				if (sources == null) {
					throw new IllegalArgumentException("No source has been provided");
				}
				if (classRepositories == null) {
					throw new IllegalArgumentException("No class repository has been provided");
				}
				return new BySourceImportsConfig(sources, classRepositories);
			}

			/**
			 * Sets the predicate that selects the class repositories to scan again, instead of using their cached
			 * content.
			 *
			 * @param pathsToBeRefreshedPredicate the predicate
			 * @return this input
			 */
			public BySourceImportsConfig refreshAllPathsThat(Predicate<FileSystemItem> pathsToBeRefreshedPredicate) {
				this.pathsToBeRefreshedPredicate = pathsToBeRefreshedPredicate;
				return this;
			}

			/**
			 * Sets a filter of the class files whose class paths are searched too.
			 *
			 * @param additionalFileFilter the filter
			 * @return this input
			 */
			public BySourceImportsConfig withAdditionalFileFilter(Predicate<FileSystemItem> additionalFileFilter) {
				this.additionalFileFilter = additionalFileFilter;
				return this;
			}
		}

		/**
		 * The inputs of the {@code compute} methods that load the classes to test them.
		 */
		public interface ByClasses {

			/**
			 * The input of {@link ClassPathHelper#compute(Compute.ByClasses.Config)}.
			 */
			public static class Config {
				Collection<String> classRepositories;
				Collection<String> pathsToBeRefreshed;
				ClassCriteria classCriteria;

				Config(Collection<String> classRepositories) {
					this.classRepositories = classRepositories;
				}

				/**
				 * Creates the input for some class repositories.
				 *
				 * @param classRepositories the class repositories to scan
				 * @return the new input
				 * @throws IllegalArgumentException if the class repositories are {@code null}
				 */
				public static Config create(Collection<String> classRepositories) {
					if (classRepositories == null) {
						throw new IllegalArgumentException("No class repository has been provided");
					}
					return new Config(classRepositories);
				}

				/**
				 * Sets the absolute paths of the class repositories to scan again, instead of using their cached
				 * content.
				 *
				 * @param pathsToBeRefreshed the absolute paths
				 * @return this input
				 */
				public Config refreshPaths(Collection<String> pathsToBeRefreshed) {
					this.pathsToBeRefreshed = pathsToBeRefreshed;
					return this;
				}

				/**
				 * Sets the class criteria that selects the classes.
				 *
				 * @param classCriteria the class criteria
				 * @return this input
				 */
				public Config withClassFilter(ClassCriteria classCriteria) {
					this.classCriteria = classCriteria;
					return this;
				}
			}

			/**
			 * The input of {@link ClassPathHelper#compute(Compute.ByClasses.AndBySourceImportsConfig)}.
			 */
			public static class AndBySourceImportsConfig {
				/**
				 * The sources whose imported classes are searched.
				 */
				public Collection<String> sources;
				/**
				 * The class repositories to scan.
				 */
				public Collection<String> classRepositories;
				/**
				 * A class criteria whose classes are searched too.
				 */
				public ClassCriteria additionalClassCriteria;

				AndBySourceImportsConfig(Collection<String> sources, Collection<String> classRepositories) {
					this.sources = sources;
					this.classRepositories = classRepositories;
				}


				/**
				 * Creates the input for some sources.
				 *
				 * @param sources the sources whose imported classes are searched
				 * @param classRepositories the class repositories to scan
				 * @return the new input
				 * @throws IllegalArgumentException if an argument is {@code null}
				 */
				public static ByClasses.AndBySourceImportsConfig create(
					Collection<String>sources, Collection<String> classRepositories
				) {
					if (sources == null) {
						throw new IllegalArgumentException("No source has been provided");
					}
					if (classRepositories == null) {
						throw new IllegalArgumentException("No class repository has been provided");
					}
					return new ByClasses.AndBySourceImportsConfig(sources, classRepositories);
				}

				/**
				 * Sets the class repositories to scan.
				 *
				 * @param classRepositories the class repositories
				 * @return this input
				 */
				public AndBySourceImportsConfig setClassRepositories(Collection<String> classRepositories) {
					this.classRepositories = classRepositories;
					return this;
				}

				/**
				 * Sets a class criteria whose classes are searched too.
				 *
				 * @param additionalClassCriteria the class criteria
				 * @return this input
				 */
				public AndBySourceImportsConfig withAdditionalClassFilter(ClassCriteria additionalClassCriteria) {
					this.additionalClassCriteria = additionalClassCriteria;
					return this;
				}
			}
		}
	}
}
