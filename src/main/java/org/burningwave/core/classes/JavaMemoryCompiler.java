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
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.burningwave.core.Closeable;
import org.burningwave.core.concurrent.QueuedTaskExecutor.ProducerTask;
import org.burningwave.core.io.FileSystemItem;
import org.burningwave.core.io.PathHelper;

/**
 * Compiles source code in memory through the Java compiler of the JDK, in a background task. The class paths of the
 * compilation are passed to the compiler as they are; when the compiler cannot find a package or a class, the compiler
 * searches it in the folder of the classes compiled before and in the class repositories, which are scanned for the
 * classes imported by the sources, and adds the class paths found. The compiled classes can be stored in a folder: by
 * default a subfolder of the folder of the compiled classes, a temporary folder of the library where the next
 * compilations also search the classes that they cannot find.
 * <p>
 * The Java memory compiler is supplied by
 * {@link org.burningwave.core.assembler.ComponentSupplier#getJavaMemoryCompiler()}.
 */
public interface JavaMemoryCompiler {

	/**
	 * The configuration of the Java memory compiler.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the Java memory compiler.
		 */
		public static abstract class Key {
			/**
			 * The key of the group of the default class paths of the compiler: by default the class path of the JVM,
			 * the jar files in the {@code lib} folders of the Java home and the paths of the
			 * {@link #ADDITIONAL_CLASS_PATHS} group.
			 */
			public static final String CLASS_PATHS =  PathHelper.Configuration.Key.PATHS_PREFIX + "java-memory-compiler.class-paths";
			/**
			 * The key of the group of the class paths that are never added to the compiler: by default the jar of the
			 * Surefire booter.
			 */
			public static final String BLACK_LISTED_CLASS_PATHS =  PathHelper.Configuration.Key.PATHS_PREFIX + "java-memory-compiler.black-listed-class-paths";
			/**
			 * The key of the group of paths added to the {@link #CLASS_PATHS} group, empty by default.
			 */
			public static final String ADDITIONAL_CLASS_PATHS =  PathHelper.Configuration.Key.PATHS_PREFIX + "java-memory-compiler.additional-class-paths";
			/**
			 * The key of the group of the default class repositories of the compiler: by default the jmod files of the
			 * JDK and the paths of the {@link #ADDITIONAL_CLASS_REPOSITORIES} group.
			 */
			public static final String CLASS_REPOSITORIES =  PathHelper.Configuration.Key.PATHS_PREFIX + "java-memory-compiler.class-repositories";
			/**
			 * The key of the group of paths added to the {@link #CLASS_REPOSITORIES} group, empty by default.
			 */
			public static final String ADDITIONAL_CLASS_REPOSITORIES =  PathHelper.Configuration.Key.PATHS_PREFIX + "java-memory-compiler.additional-class-repositories";
		}

		/**
		 * The default values of the configuration properties of the Java memory compiler.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(
				Key.CLASS_PATHS,
				PathHelper.Configuration.Key.MAIN_CLASS_PATHS_PLACE_HOLDER + IterableObjectHelper.getDefaultValuesSeparator() +
				"${" + PathHelper.Configuration.Key.MAIN_CLASS_PATHS_EXTENSION + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${" + Configuration.Key.ADDITIONAL_CLASS_PATHS + "}"
			);
			defaultValues.put(
				Key.CLASS_REPOSITORIES,
				"${" + PathHelper.Configuration.Key.MAIN_CLASS_REPOSITORIES + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${" + Configuration.Key.ADDITIONAL_CLASS_REPOSITORIES + "}" + IterableObjectHelper.getDefaultValuesSeparator()
			);
			defaultValues.put(
				Key.BLACK_LISTED_CLASS_PATHS,
				"//${paths.main-class-paths}/..//children:.*?surefirebooter[^\\/\\\\]{0,}\\.jar"  + IterableObjectHelper.getDefaultValuesSeparator()
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	/**
	 * Creates a Java memory compiler. Usually it is not called directly: it is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getJavaMemoryCompiler()}.
	 *
	 * @param pathHelper the path helper used to resolve the paths of the configuration
	 * @param classPathHelper the class path helper that finds the class paths of the classes that the compiler cannot
	 * find
	 * @param config the configuration of the compiler
	 * @return the new Java memory compiler
	 */
	public static JavaMemoryCompiler create(
		PathHelper pathHelper,
		ClassPathHelper classPathHelper,
		Map<?, ?> config
	) {
		return new JavaMemoryCompilerImpl(pathHelper, classPathHelper, config);
	}

	/**
	 * Compiles the sources of a configuration in a background task.
	 *
	 * @param config the configuration of the compilation
	 * @return the task of the compilation, whose result is the {@link Compilation.Result}; if the compilation fails,
	 * the task holds the exception
	 */
	public ProducerTask<Compilation.Result> compile(Compilation.Config config);

	/**
	 * The types of a compilation: its configuration, its result and its exception.
	 */
	public static class Compilation {

		/**
		 * The configuration of a compilation: the sources, the class paths, the class repositories and where the
		 * compiled classes are stored. By default the compiled classes are stored in the {@code common} subfolder of
		 * the folder of the compiled classes.
		 */
		public static class Config {
			private Collection<String> sources;

			private Collection<String> classPaths;
			private Collection<String> additionalClassPaths;

			private Collection<String> blackListedClassPaths;
			private Collection<String> additionalBlackListedClassPaths;

			private Collection<String> classRepositories;
			private Collection<String> additionalClassRepositories;

			private String compiledClassesStorage;
			private boolean useTemporaryFolderForStoring;
			Map<String, String> extraParameters;

			private Config() {
				this.sources = new HashSet<>();
				storeCompiledClassesToTemporaryFolder("common");
			}

			/**
			 * Creates the configuration of the compilation of the sources in the collections.
			 *
			 * @param sourceCollections the collections of sources
			 * @return the new configuration
			 */
			@SafeVarargs
			public final static Config withSources(Collection<String>... sourceCollections) {
				Config compileConfig = new Config();
				for (Collection<String> sourceCollection : sourceCollections) {
					compileConfig.sources.addAll(sourceCollection);
				}
				return compileConfig;
			}

			/**
			 * Creates the configuration of the compilation of some sources.
			 *
			 * @param sources the sources
			 * @return the new configuration
			 */
			@SafeVarargs
			public final static Config withSource(String... sources) {
				return withSources(Arrays.asList(sources));
			}

			/**
			 * Creates the configuration of the compilation of the sources made by some source generators.
			 *
			 * @param sources the source generators of the compilation units
			 * @return the new configuration
			 */
			@SafeVarargs
			public final static Config forUnitSourceGenerator(UnitSourceGenerator... sources) {
				return forUnitSourceGenerators(Arrays.asList(sources));
			}

			/**
			 * Creates the configuration of the compilation of the sources made by the source generators in the
			 * collections.
			 *
			 * @param sourceCollections the collections of source generators of compilation units
			 * @return the new configuration
			 */
			@SafeVarargs
			public final static Config forUnitSourceGenerators(Collection<UnitSourceGenerator>... sourceCollections) {
				Config compileConfig = new Config();
				for (Collection<UnitSourceGenerator> sourceCollection : sourceCollections) {
					compileConfig.sources.addAll(sourceCollection.stream().map(source -> source.make()).collect(Collectors.toList()));
				}
				return compileConfig;
			}

			/**
			 * Sets whether the compiled classes are stored: if they are, and no folder has been set, they are stored in
			 * the {@code common} subfolder of the folder of the compiled classes.
			 *
			 * @param flag {@code true} to store the compiled classes
			 * @return this configuration
			 */
			public Config storeCompiledClasses(boolean flag) {
				if (flag) {
					if (compiledClassesStorage == null) {
						storeCompiledClassesToTemporaryFolder("common");
					}
				} else {
					compiledClassesStorage = null;
				}
				return this;
			}

			/**
			 * Stores the compiled classes in a subfolder of the folder of the compiled classes, a temporary folder of
			 * the library.
			 *
			 * @param folderName the name of the subfolder
			 * @return this configuration
			 */
			public Config storeCompiledClassesToTemporaryFolder(String folderName) {
				compiledClassesStorage = folderName;
				useTemporaryFolderForStoring = true;
				return this;
			}

			/**
			 * Stores the compiled classes in a folder.
			 *
			 * @param folderName the absolute path of the folder
			 * @return this configuration
			 */
			public Config storeCompiledClassesTo(String folderName) {
				compiledClassesStorage = folderName;
				useTemporaryFolderForStoring = false;
				return this;
			}

			/**
			 * Stores the compiled classes in a new subfolder, with a random name, of the folder of the compiled
			 * classes.
			 *
			 * @return this configuration
			 */
			public Config storeCompiledClassesToNewTemporaryFolder() {
				return storeCompiledClassesToTemporaryFolder(UUID.randomUUID().toString());
			}

			/**
			 * Sets the Java version of the compiled classes, through the {@code --release} option of the compiler.
			 *
			 * @param version the Java version, such as {@code "8"}
			 * @return this configuration
			 */
			public Config setVersion(String version) {
				return putExtraParameter("--release", version);
			}

			/**
			 * Adds an option of the compiler.
			 *
			 * @param parameterName the name of the option, such as {@code "--release"}
			 * @param parameterValue the value of the option
			 * @return this configuration
			 */
			public Config putExtraParameter(String parameterName, String parameterValue) {
				if (extraParameters == null) {
					extraParameters = new LinkedHashMap<>();
				}
				extraParameters.put(parameterName, parameterValue);
				return this;
			}


		////////////////////

			/**
			 * Sets the class paths of the compilation, replacing the default ones of the
			 * {@link Configuration.Key#CLASS_PATHS} group.
			 *
			 * @param classPathCollections the collections of class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config setClassPaths(Collection<String>... classPathCollections) {
				if (classPaths == null) {
					classPaths = new HashSet<>();
				}
				for (Collection<String> classPathCollection : classPathCollections) {
					classPaths.addAll(classPathCollection);
				}
				return this;
			}

			/**
			 * Sets the class paths of the compilation, replacing the default ones of the
			 * {@link Configuration.Key#CLASS_PATHS} group.
			 *
			 * @param classPaths the class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config setClassPaths(String... classPaths) {
				return setClassPaths(Arrays.asList(classPaths));
			}

		////////////////////

			/**
			 * Adds class paths to the ones of the compilation.
			 *
			 * @param classPathCollections the collections of class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config addClassPaths(Collection<String>... classPathCollections) {
				if (additionalClassPaths == null) {
					additionalClassPaths = new HashSet<>();
				}
				for (Collection<String> classPathCollection : classPathCollections) {
					additionalClassPaths.addAll(classPathCollection);
				}
				return this;
			}

			/**
			 * Adds class paths to the ones of the compilation.
			 *
			 * @param classPaths the class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config addClassPaths(String... classPaths) {
				return addClassPaths(Arrays.asList(classPaths));
			}

		////////////////////

			/**
			 * Sets the class repositories of the compilation, replacing the default ones of the
			 * {@link Configuration.Key#CLASS_REPOSITORIES} group.
			 *
			 * @param classPathCollections the collections of paths of class repositories
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config setClassRepositories(Collection<String>... classPathCollections) {
				if (classRepositories == null) {
					classRepositories = new HashSet<>();
				}
				for (Collection<String> classPathCollection : classPathCollections) {
					classRepositories.addAll(classPathCollection);
				}
				return this;
			}

			/**
			 * Sets the class repositories of the compilation, replacing the default ones of the
			 * {@link Configuration.Key#CLASS_REPOSITORIES} group.
			 *
			 * @param classPaths the paths of the class repositories
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config setClassRepository(String... classPaths) {
				return setClassRepositories(Arrays.asList(classPaths));
			}

		////////////////////

			/**
			 * Adds class repositories to the ones of the compilation.
			 *
			 * @param classPathCollections the collections of paths of class repositories
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config addClassRepositories(Collection<String>... classPathCollections) {
				if (additionalClassRepositories == null) {
					additionalClassRepositories = new HashSet<>();
				}
				for (Collection<String> classPathCollection : classPathCollections) {
					additionalClassRepositories.addAll(classPathCollection);
				}
				return this;
			}

			/**
			 * Adds class repositories to the ones of the compilation.
			 *
			 * @param classPaths the paths of the class repositories
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config addClassRepository(String... classPaths) {
				return addClassRepositories(Arrays.asList(classPaths));
			}

		////////////////////

			/**
			 * Sets the class paths that are never added to the compiler, replacing the default ones of the
			 * {@link Configuration.Key#BLACK_LISTED_CLASS_PATHS} group.
			 *
			 * @param classPathCollections the collections of class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config setBlackListedClassPaths(Collection<String>... classPathCollections) {
				if (blackListedClassPaths == null) {
					blackListedClassPaths = new HashSet<>();
				}
				for (Collection<String> classPathCollection : classPathCollections) {
					blackListedClassPaths.addAll(classPathCollection);
				}
				return this;
			}

			/**
			 * Sets the class paths that are never added to the compiler, replacing the default ones of the
			 * {@link Configuration.Key#BLACK_LISTED_CLASS_PATHS} group.
			 *
			 * @param classPaths the class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config setBlackListedClassPaths(String... classPaths) {
				return setBlackListedClassPaths(Arrays.asList(classPaths));
			}

		////////////////////

			/**
			 * Adds class paths that are never added to the compiler.
			 *
			 * @param classPathCollections the collections of class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config addBlackListedClassPaths(Collection<String>... classPathCollections) {
				if (additionalBlackListedClassPaths == null) {
					additionalBlackListedClassPaths = new HashSet<>();
				}
				for (Collection<String> classPathCollection : classPathCollections) {
					additionalBlackListedClassPaths.addAll(classPathCollection);
				}
				return this;
			}

			/**
			 * Adds class paths that are never added to the compiler.
			 *
			 * @param classPaths the class paths
			 * @return this configuration
			 */
			@SafeVarargs
			public final Config addBlackListedClassPaths(String... classPaths) {
				return addBlackListedClassPaths(Arrays.asList(classPaths));
			}

		////////////////////

			Collection<String> getSources() {
				return sources;
			}

			Collection<String> getClassPaths() {
				return classPaths;
			}

			Collection<String> getAdditionalClassPaths() {
				return additionalClassPaths;
			}

			Collection<String> getClassRepositories() {
				return classRepositories;
			}

			Collection<String> getAdditionalClassRepositories() {
				return additionalClassRepositories;
			}

			Collection<String> getBlackListedClassPaths() {
				return blackListedClassPaths;
			}

			Collection<String> getAdditionalBlackListedClassPaths() {
				return additionalBlackListedClassPaths;
			}

			boolean isStoringCompiledClassesEnabled() {
				return compiledClassesStorage != null;
			}

			String getCompiledClassesStorage() {
				return compiledClassesStorage;
			}

			boolean useTemporaryFolderForStoring() {
				return useTemporaryFolderForStoring;
			}

			Map<String, String> getExtraParameters() {
				return extraParameters;
			}

		}



		/**
		 * The result of a compilation.
		 */
		public static class Result implements Closeable {
			private FileSystemItem classPath;
			private Map<String, ByteBuffer> compiledFiles;
			private Collection<String> dependencies;


			Result(FileSystemItem classPath, Map<String, ByteBuffer> compiledFiles, Collection<String> classPaths) {
				this.classPath = classPath;
				this.compiledFiles = compiledFiles;
				this.dependencies = classPaths;
			}


			/**
			 * Returns the folder where the compiled classes have been stored.
			 *
			 * @return the folder, or {@code null} if the compiled classes have not been stored
			 */
			public FileSystemItem getClassPath() {
				return classPath;
			}


			/**
			 * Returns the byte code of the compiled classes.
			 *
			 * @return the byte code of the compiled classes, mapped by class name
			 */
			public Map<String, ByteBuffer> getCompiledFiles() {
				return compiledFiles;
			}


			/**
			 * Returns the class paths used by the compiler, the ones found in the class repositories included.
			 *
			 * @return the class paths used by the compiler
			 */
			public Collection<String> getDependencies() {
				return dependencies;
			}


			/**
			 * Releases the byte code and the class paths held by this result.
			 */
			@Override
			public void close() {
				compiledFiles.clear();
				dependencies.clear();
				classPath = null;
			}

		}

		/**
		 * The exception thrown when the sources cannot be compiled.
		 */
		public static class Exception extends RuntimeException {

			private static final long serialVersionUID = 4515340268068466479L;

			/**
			 * Creates the exception.
			 *
			 * @param s the message
			 */
			public Exception(String s) {
				super(s);
			}

			/**
			 * Creates the exception.
			 *
			 * @param s the message
			 * @param cause the cause
			 */
			public Exception(String s, Throwable cause) {
				super(s, cause);
			}
		}
	}
}