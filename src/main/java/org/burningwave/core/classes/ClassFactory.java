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


import static org.burningwave.core.assembler.StaticComponentContainer.ClassLoaders;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;

import org.burningwave.core.Closeable;
import org.burningwave.core.assembler.ComponentSupplier;
import org.burningwave.core.classes.ClassPathHelper.Compute;
import org.burningwave.core.classes.JavaMemoryCompiler.Compilation;
import org.burningwave.core.concurrent.QueuedTaskExecutor.ProducerTask;
import org.burningwave.core.function.Executor;
import org.burningwave.core.io.FileSystemItem;
import org.burningwave.core.io.PathHelper;
import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;

/**
 * Compiles source code in memory and loads the classes that it declares. The source code is supplied through
 * {@link UnitSourceGenerator} objects, and the classes are defined, by default, in the default class loader of the
 * class factory, set through the {@link Configuration.Key#DEFAULT_CLASS_LOADER} property.
 * <p>
 * {@link #loadOrBuildAndDefine(UnitSourceGenerator...)} returns a {@link ClassRetriever}, which loads each class
 * through the class loader if the class loader can already find it; otherwise it compiles the sources, only once, and
 * defines the class:
 * <pre>{@code
 * UnitSourceGenerator unitSG = UnitSourceGenerator.create("org.example").addClass(
 *     ClassSourceGenerator.create(
 *         TypeDeclarationSourceGenerator.create("Greeter")
 *     ).addModifier(Modifier.PUBLIC).addMethod(
 *         FunctionSourceGenerator.create("greet").setReturnType(String.class)
 *         .addModifier(Modifier.PUBLIC).addBodyCodeLine("return \"Hello\";")
 *     )
 * );
 * try (ClassFactory.ClassRetriever classRetriever = componentSupplier.getClassFactory().loadOrBuildAndDefine(unitSG)) {
 *     Class<?> greeterClass = classRetriever.get("org.example.Greeter");
 * }
 * }</pre>
 * The class factory is supplied by {@link ComponentSupplier#getClassFactory()}.
 */
public interface ClassFactory {

	/**
	 * The configuration of the class factory.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the class factory.
		 */
		public static abstract class Key {

			/**
			 * The key of the property that sets the default class loader of the class factory, where the classes are
			 * defined: its value can be a function that receives the component supplier and returns the class loader,
			 * or the source code that returns it. By default it is the {@link PathScannerClassLoader} of the component
			 * container.
			 */
			public static final String DEFAULT_CLASS_LOADER = "class-factory.default-class-loader";

			/**
			 * The key of the group of paths where a {@link ClassRetriever} searches the classes required by the
			 * generated classes that its class loader cannot find: by default the class paths and the class
			 * repositories of the {@link JavaMemoryCompiler}, plus the paths of the
			 * {@link #ADDITIONAL_CLASS_REPOSITORIES_FOR_DEFAULT_CLASS_LOADER} group.
			 */
			public static final String CLASS_REPOSITORIES_FOR_DEFAULT_CLASS_LOADER = PathHelper.Configuration.Key.PATHS_PREFIX + "class-factory.default-class-loader.class-repositories";
			/**
			 * The key of the group of paths added to the {@link #CLASS_REPOSITORIES_FOR_DEFAULT_CLASS_LOADER} group,
			 * empty by default.
			 */
			public static final String ADDITIONAL_CLASS_REPOSITORIES_FOR_DEFAULT_CLASS_LOADER =
				PathHelper.Configuration.Key.PATHS_PREFIX + "class-factory.default-class-loader." + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_KEY + ".additional-class-repositories";
			/**
			 * The key of the property that sets how the class factory recognizes the class files when it reads the byte
			 * code of the classes from the class repositories, by default the value of the
			 * {@link ClassPathScanner.Configuration.Key#DEFAULT_CHECK_FILE_OPTIONS} property.
			 */
			public static final String BYTE_CODE_HUNTER_SEARCH_CONFIG_CHECK_FILE_OPTIONS = "class-factory.byte-code-hunter.search-config.check-file-option";

		}

		/**
		 * The default values of the configuration properties of the class factory.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			//DEFAULT_VALUES.put(Key.DEFAULT_CLASS_LOADER, Thread.currentThread().getContextClassLoader());
			defaultValues.put(Configuration.Key.DEFAULT_CLASS_LOADER + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_IMPORTS_SUFFIX,
				"${"+ CodeExecutor.Configuration.Key.COMMON_IMPORTS + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${"+ Configuration.Key.DEFAULT_CLASS_LOADER + "." + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_KEY + ".additional-imports}" + IterableObjectHelper.getDefaultValuesSeparator() +
				PathScannerClassLoader.class.getName() + IterableObjectHelper.getDefaultValuesSeparator()
			);
			defaultValues.put(Configuration.Key.DEFAULT_CLASS_LOADER + CodeExecutor.Configuration.Key.PROPERTIES_FILE_SUPPLIER_NAME_SUFFIX, ClassFactory.class.getPackage().getName() + ".DefaultClassLoaderRetrieverForClassFactory");
			//DEFAULT_VALUES.put(Key.DEFAULT_CLASS_LOADER, "(Supplier<ClassLoader>)() -> ((ComponentSupplier)parameter[0]).getClassHunter().getPathScannerClassLoader()");
			defaultValues.put(
				Key.DEFAULT_CLASS_LOADER,
				(Function<ComponentSupplier, ClassLoader>)(componentSupplier) ->
					componentSupplier.getPathScannerClassLoader()
			);
			defaultValues.put(
				Key.CLASS_REPOSITORIES_FOR_DEFAULT_CLASS_LOADER,
				"${" + JavaMemoryCompiler.Configuration.Key.CLASS_PATHS + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${" + JavaMemoryCompiler.Configuration.Key.CLASS_REPOSITORIES + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${" + Key.ADDITIONAL_CLASS_REPOSITORIES_FOR_DEFAULT_CLASS_LOADER + "}"
			);
			defaultValues.put(
				Key.BYTE_CODE_HUNTER_SEARCH_CONFIG_CHECK_FILE_OPTIONS,
				"${" + ClassPathScanner.Configuration.Key.DEFAULT_CHECK_FILE_OPTIONS + "}"
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}
	}

	/**
	 * Creates a class factory. Usually it is not called directly: the class factory is supplied by
	 * {@link ComponentSupplier#getClassFactory()}.
	 *
	 * @param byteCodeHunter the byte code hunter used to read the classes from the class repositories
	 * @param classPathHunterSupplier the supplier of the class path hunter
	 * @param javaMemoryCompiler the compiler of the sources
	 * @param pathHelper the path helper used to resolve the paths of the configuration
	 * @param classPathHelper the class path helper that finds the class paths of the classes required
	 * @param defaultClassLoaderSupplier the default class loader, or a supplier of it
	 * @param config the configuration of the class factory
	 * @return the new class factory
	 */
	public static ClassFactory create(
		ByteCodeHunter byteCodeHunter,
		Supplier<ClassPathHunter> classPathHunterSupplier,
		JavaMemoryCompiler javaMemoryCompiler,
		PathHelper pathHelper,
		ClassPathHelper classPathHelper,
		Object defaultClassLoaderSupplier,
		Map<?, ?> config
	) {
		return new ClassFactoryImpl(
			byteCodeHunter,
			classPathHunterSupplier,
			javaMemoryCompiler,
			pathHelper,
			classPathHelper,
			defaultClassLoaderSupplier,
			config
		);
	}

	/**
	 * Prepares the loading of the classes declared by the source generators in the default class loader of the class
	 * factory: see {@link #loadOrBuildAndDefine(LoadOrBuildAndDefineConfigAbst)}.
	 *
	 * @param unitsCode the source generators of the compilation units
	 * @return the class retriever of the classes, which must be closed when it is no longer needed
	 */
	public ClassRetriever loadOrBuildAndDefine(UnitSourceGenerator... unitsCode);

	/**
	 * Prepares the loading of the classes declared by the source generators of a configuration. The returned
	 * {@link ClassRetriever} loads each class through the class loader of the configuration, or the default class
	 * loader of the class factory, if that class loader can find it; otherwise it compiles the sources in a background
	 * task, only once, and defines the class from the compiled byte code. Unless
	 * {@link LoadOrBuildAndDefineConfig#virtualizeClasses(boolean)} disables it, each generated class also implements
	 * {@link org.burningwave.core.Virtual}.
	 *
	 * @param <L> the type of the configuration
	 * @param config the configuration, usually a {@link LoadOrBuildAndDefineConfig}
	 * @return the class retriever of the classes, which must be closed when it is no longer needed
	 */
	public <L extends LoadOrBuildAndDefineConfigAbst<L>> ClassRetriever loadOrBuildAndDefine(L config);

	/**
	 * Closes all the class retrievers created by this class factory that are still open.
	 */
	public void closeClassRetrievers();

	/**
	 * Resets this class factory: the default class loader is retrieved again from the configuration the next time that
	 * it is needed.
	 *
	 * @param closeClassRetrievers if {@code true}, also closes the class retrievers created by this class factory
	 */
	public void reset(boolean closeClassRetrievers);

	/**
	 * Retrieves the classes prepared by {@link ClassFactory#loadOrBuildAndDefine(LoadOrBuildAndDefineConfigAbst)}: each
	 * class is loaded through the class loader of the retriever if it can find it, otherwise it is compiled, only once
	 * for all the classes, and defined. It must be closed when it is no longer needed.
	 */
	public static class ClassRetriever implements Closeable {
		ClassLoader classLoader;
		ClassFactory classFactory;
		Supplier<Compilation.Config> compilationConfigSupplier;
		Compilation.Config compilationConfig;
		AtomicReference<Map<String, ByteBuffer>> byteCodesWrapper;
		Collection<String> uSGClassNames;
		boolean compilationClassPathHasBeenAdded;
		boolean isItPossibleToAddClassPaths;
		Collection<String> classesSearchedInAdditionalClassRepositoriesForClassLoader;
		Collection<String> classesSearchedInCompilationDependenciesPaths;
		Collection<String> additionalClassRepositoriesForClassLoader;
		ProducerTask<Compilation.Result> compilationTask;
		boolean useOneShotJavaCompiler;
		ClassPathHelper classPathHelper;
		JavaMemoryCompiler compiler;

		ClassRetriever (
			ClassFactory classFactory,
			Function<ClassRetriever, ClassLoader> classLoaderSupplier,
			Supplier<Compilation.Config> compileConfigSupplier,
			boolean useOneShotJavaCompiler,
			Collection<String> additionalClassRepositoriesForClassLoader,
			Collection<String> uSGClassNames
		) {
			this.classLoader = classLoaderSupplier.apply(this);
			this.classFactory = classFactory;
			((ClassFactoryImpl)this.classFactory).register(this);
			this.byteCodesWrapper = new AtomicReference<>();
			this.isItPossibleToAddClassPaths = ClassLoaders.isItPossibleToAddClassPaths(classLoader);
			this.classesSearchedInAdditionalClassRepositoriesForClassLoader = new HashSet<>();
			this.classesSearchedInCompilationDependenciesPaths = new HashSet<>();
			this.additionalClassRepositoriesForClassLoader = additionalClassRepositoriesForClassLoader;
			this.uSGClassNames = uSGClassNames;
			this.compilationConfigSupplier = compileConfigSupplier;
			this.useOneShotJavaCompiler = useOneShotJavaCompiler;
		}

		/**
		 * Returns a class: if the class loader of this retriever cannot find it, the sources are compiled, if they have
		 * not been yet, and the class is defined from the compiled byte code. The classes that the class requires and
		 * that the class loader cannot find are searched in the class repositories of the configuration and in the
		 * class paths used by the compiler. If the class cannot be found, this method throws a
		 * {@link ClassNotFoundException}, even though it does not declare it.
		 *
		 * @param className the name of the class
		 * @return the class
		 */
		public Class<?> get(String className) {
			try {
				try {
					try {
						try {
							try {
								try {
									return classLoader.loadClass(className);
								} catch (ClassNotFoundException | NoClassDefFoundError exc) {
									if (!isItPossibleToAddClassPaths || compilationClassPathHasBeenAdded || !getCompilationConfig().isStoringCompiledClassesEnabled()) {
										throw exc;
									}
									Compilation.Result compilationResult = getCompilationResult();
									compilationClassPathHasBeenAdded = true;
									ClassLoaders.addClassPath(
										classLoader,
										compilationResult.getClassPath().getAbsolutePath()::equals,
										compilationResult.getClassPath().getAbsolutePath()
									);
									return get(className);
								}
							} catch (ClassNotFoundException | NoClassDefFoundError exc) {
								Compilation.Result compilationResult = getCompilationResult();
								Map<String, ByteBuffer> compiledClasses = new HashMap<>(compilationResult.getCompiledFiles());
								if (compiledClasses.containsKey(className)) {
									return ClassLoaders.loadOrDefineByByteCode(className, compiledClasses, classLoader);
								}
								throw exc;
							}
						} catch (ClassNotFoundException | NoClassDefFoundError exc) {
							if (!isItPossibleToAddClassPaths) {
								throw exc;
							}
							Collection<String> notFoundClasses = Classes.retrieveNames(exc);
							if (classesSearchedInAdditionalClassRepositoriesForClassLoader.containsAll(notFoundClasses)) {
								throw exc;
							}
							Collection<String> whereToFind = new HashSet<>(additionalClassRepositoriesForClassLoader);
							String absolutePathOfCompiledFilesClassPath = getCompilationResult().getClassPath().getAbsolutePath();
							whereToFind.add(absolutePathOfCompiledFilesClassPath);
							classesSearchedInAdditionalClassRepositoriesForClassLoader.addAll(notFoundClasses);
							if (!classPathHelper.compute(
								Compute.AndAddToClassLoaderConfig.create(classLoader, whereToFind, className)
								.setClassesRequiredByTheClassToBeLoaded(notFoundClasses)
								.refreshPaths(Arrays.asList(absolutePathOfCompiledFilesClassPath))
							).isEmpty()) {
								return get(className);
							}
							throw exc;
						}
					} catch (ClassNotFoundException | NoClassDefFoundError exc) {
						if (!isItPossibleToAddClassPaths) {
							throw exc;
						}
						Collection<String> notFoundClasses = Classes.retrieveNames(exc);
						if (classesSearchedInCompilationDependenciesPaths.containsAll(notFoundClasses)) {
							throw exc;
						}
						Compilation.Result compilationResult = getCompilationResult();
						Collection<String> classPaths = new HashSet<>(compilationResult.getDependencies());
						Collection<String> classPathsToBeRefreshed = new HashSet<>();
						if (getCompilationConfig().isStoringCompiledClassesEnabled()) {
							String compilationResultAbsolutePath = compilationResult.getClassPath().getAbsolutePath();
							classPaths.add(compilationResultAbsolutePath);
							classPathsToBeRefreshed.add(compilationResultAbsolutePath);
						}
						classesSearchedInCompilationDependenciesPaths.addAll(notFoundClasses);
						if (!classPathHelper.compute(
								Compute.AndAddToClassLoaderConfig.create(classLoader, classPaths, className)
								.setClassesRequiredByTheClassToBeLoaded(notFoundClasses)
								.refreshPaths(classPathsToBeRefreshed)
						).isEmpty()) {
							return get(className);
						}
						throw exc;
					}
				} catch (ClassNotFoundException | NoClassDefFoundError | Classes.Loaders.UnsupportedException exc) {
					return ClassLoaders.loadOrDefineByByteCode(className,
						loadBytecodesFromClassPaths(
							this.byteCodesWrapper,
							getCompilationResult().getCompiledFiles(),
							additionalClassRepositoriesForClassLoader
						).get(), classLoader
					);
				}
			} catch (ClassNotFoundException | NoClassDefFoundError exc) {
				return Executor.get(() -> {
					return ClassLoaders.loadOrDefineByByteCode(className,
						loadBytecodesFromClassPaths(
							this.byteCodesWrapper,
							getCompilationResult().getCompiledFiles(),
							additionalClassRepositoriesForClassLoader,
							getCompilationResult().getDependencies()
						).get(), classLoader
					);
				});
			}
		}

		private ProducerTask<Compilation.Result> getCompilationTask() {
			if (this.compilationTask == null) {
				synchronized (compilationConfigSupplier) {
					if (this.compilationTask == null) {
						classPathHelper = !useOneShotJavaCompiler ? ((ClassFactoryImpl)this.classFactory).classPathHelper : ClassPathHelper.create(
							((ClassFactoryImpl)this.classFactory).getClassPathHunter(),
							((ClassFactoryImpl)this.classFactory).config
						);

						compiler = !useOneShotJavaCompiler ?
							((ClassFactoryImpl)this.classFactory).javaMemoryCompiler :
							JavaMemoryCompiler.create(
								((ClassFactoryImpl)this.classFactory).pathHelper,
								classPathHelper,
								((ClassFactoryImpl)this.classFactory).config
							);
						this.compilationTask = compiler.compile(getCompilationConfig());
					}
				}
			}
			return this.compilationTask;
		}

		private Compilation.Result getCompilationResult() {
			Compilation.Result compilationResult = getCompilationTask().join();
			if (getCompilationTask().getException() != null) {
				org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(getCompilationTask().getException());
			}
			return compilationResult;
		}

		private Compilation.Config getCompilationConfig() {
			if (compilationConfig == null) {
				synchronized (compilationConfigSupplier) {
					if (compilationConfig == null) {
						compilationConfig = compilationConfigSupplier.get();
					}
				}
			}
			return compilationConfig;

		}

		@SafeVarargs
		private final AtomicReference<Map<String, ByteBuffer>> loadBytecodesFromClassPaths(
			AtomicReference<Map<String, ByteBuffer>> retrievedBytecodes,
			Map<String, ByteBuffer> extraBytecode,
			Collection<String>... classPaths
		) {
			if (retrievedBytecodes.get() == null) {
				try(ByteCodeHunter.SearchResult result = ((ClassFactoryImpl)this.classFactory).byteCodeHunter.findBy(
					SearchConfig.forPaths(
						classPaths
					).setFileFilter(
						FileSystemItem.Criteria.forClassTypeFiles(
							IterableObjectHelper.resolveStringValue(
								ResolveConfig.forNamedKey(Configuration.Key.BYTE_CODE_HUNTER_SEARCH_CONFIG_CHECK_FILE_OPTIONS)
								.on(((ClassFactoryImpl)this.classFactory).config)
								.withDefaultValues(Configuration.DEFAULT_VALUES)
							)
						)
					).optimizePaths(
						true
					)
				)) {
					Map<String, ByteBuffer> extraClassPathsForClassLoaderByteCodes = new HashMap<>();
					result.getItemsFoundFlatMap().values().forEach(javaClass -> {
						extraClassPathsForClassLoaderByteCodes.put(javaClass.getName(), javaClass.getByteCode());
					});
					retrievedBytecodes.set(extraClassPathsForClassLoaderByteCodes);
				}
				if (extraBytecode != null) {
					if (extraBytecode != null) {
						retrievedBytecodes.get().putAll(extraBytecode);
					}
				}
			}
			return retrievedBytecodes;
		}

		/**
		 * Returns all the classes declared by the source generators of this retriever, loading or defining them.
		 *
		 * @return the classes
		 */
		public Collection<Class<?>> getAllCompiledClasses() {
			Collection<Class<?>> classes = new HashSet<>();
			for(String className : uSGClassNames) {
				classes.add(get(className));
			}
			return classes;
		}

		/**
		 * Returns some classes, as {@link #get(String)} does.
		 *
		 * @param classesName the names of the classes
		 * @return the classes
		 */
		public Collection<Class<?>> get(String... classesName) {
			Collection<Class<?>> classes = new HashSet<>();
			for(String className : classesName) {
				classes.add(get(className));
			}
			return classes;
		}

		/**
		 * Closes this retriever in a background task: it unregisters it from its class loader, which is closed if it is
		 * a {@link MemoryClassLoader} without other clients, and releases the result of the compilation.
		 */
		@Override
		public void close() {
			closeResources(() -> this.classLoader == null, task -> {
				if (classLoader instanceof MemoryClassLoader) {
					((MemoryClassLoader)classLoader).unregister(this, true);
				}
				if (compilationTask != null && compilationTask.abortOrWaitForFinish().isStarted()) {
					Compilation.Result compilationResult = compilationTask.join();
					if (compilationResult != null) {
						compilationResult.close();
					}
				}
				compilationConfigSupplier = null;
				compilationConfig = null;
				compilationTask = null;
				if (useOneShotJavaCompiler) {
					((Closeable)compiler).close();
					((Closeable)classPathHelper).close();
				}
				compiler = null;
				classPathHelper = null;
				classLoader = null;
				if (byteCodesWrapper != null) {
					if (byteCodesWrapper.get() != null) {
						byteCodesWrapper.get().clear();
					}
					byteCodesWrapper.set(null);
				}
				byteCodesWrapper = null;
				this.classLoader = null;
				uSGClassNames.clear();
				uSGClassNames = null;
				classesSearchedInAdditionalClassRepositoriesForClassLoader.clear();
				classesSearchedInAdditionalClassRepositoriesForClassLoader = null;
				classesSearchedInCompilationDependenciesPaths.clear();
				classesSearchedInCompilationDependenciesPaths = null;
				additionalClassRepositoriesForClassLoader.clear();
				additionalClassRepositoriesForClassLoader = null;
 				try {
 					((ClassFactoryImpl)this.classFactory).unregister(this);
				} catch (NullPointerException exc) {
					ManagedLoggerRepository.logWarn(getClass()::getName, "Exception while unregistering {}: classFactory is closed", this);
				}
 				this.classFactory = null;
			});
		}
	}

}
