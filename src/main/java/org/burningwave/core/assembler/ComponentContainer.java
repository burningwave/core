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
package org.burningwave.core.assembler;

import static org.burningwave.core.assembler.StaticComponentContainer.BackgroundExecutor;
import static org.burningwave.core.assembler.StaticComponentContainer.Cache;
import static org.burningwave.core.assembler.StaticComponentContainer.ClassLoaders;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.Fields;
import static org.burningwave.core.assembler.StaticComponentContainer.GlobalProperties;
import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;

import java.io.IOException;
import java.text.ParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.burningwave.core.Component;
import org.burningwave.core.Executable;
import org.burningwave.core.classes.ByteCodeHunter;
import org.burningwave.core.classes.ClassFactory;
import org.burningwave.core.classes.ClassHunter;
import org.burningwave.core.classes.ClassPathHelper;
import org.burningwave.core.classes.ClassPathHunter;
import org.burningwave.core.classes.ClassPathScanner;
import org.burningwave.core.classes.CodeExecutor;
import org.burningwave.core.classes.ExecuteConfig;
import org.burningwave.core.classes.FunctionalInterfaceFactory;
import org.burningwave.core.classes.JavaMemoryCompiler;
import org.burningwave.core.classes.PathScannerClassLoader;
import org.burningwave.core.classes.SearchResult;
import org.burningwave.core.concurrent.QueuedTaskExecutor;
import org.burningwave.core.concurrent.QueuedTaskExecutor.Task;
import org.burningwave.core.io.FileSystemItem;
import org.burningwave.core.io.PathHelper;
import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;
import org.burningwave.core.iterable.Properties;
import org.burningwave.core.iterable.Properties.Event;


/**
 * The dynamic component container: it creates the dynamic components of the library, such as the hunters, the
 * {@link ClassFactory} and the {@link CodeExecutor}, the first time that they are requested, and configures them
 * through its own configuration.
 * <p>
 * The singleton instance returned by {@link #getInstance()} reads its configuration from the
 * {@code burningwave.properties} files found in the class paths, while the {@code create} methods create other
 * containers, configured through other files or through a map. The configuration of a container is made of:
 * <ul>
 * <li>the values of the {@link StaticComponentContainer#GlobalProperties GlobalProperties};</li>
 * <li>the values read from the configuration files, or from the map, which override the previous ones;</li>
 * <li>the default values of the components, for the keys not set by the previous sources.</li>
 * </ul>
 * Later changes of the {@link StaticComponentContainer#GlobalProperties GlobalProperties} are copied into the
 * configuration of every container.
 * <p>
 * For example:
 * <pre>{@code
 * ComponentSupplier componentSupplier = ComponentContainer.getInstance();
 * ComponentSupplier customComponentSupplier = ComponentContainer.create("custom-burningwave.properties");
 * ClassHunter classHunter = customComponentSupplier.getClassHunter();
 * }</pre>
 */
@SuppressWarnings({"unchecked", "resource"})
public class ComponentContainer implements ComponentSupplier, Properties.Listener {

	/**
	 * The configuration of the component containers that is not specific to a single component.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the component containers.
		 */
		public static abstract class Key {

			/**
			 * The key of the property that contains the source code of the operations that a container executes in a
			 * background task after its initialization, that is when its first component is requested.
			 * <p>
			 * The code is executed through the {@link CodeExecutor} of the container, which passes the container as the
			 * first element of the {@code parameter} array: if the code returns a collection of tasks, the background
			 * task waits for them to finish, and so does {@link ComponentContainer#waitForAfterInitTask()}. The imports
			 * of the code are read from the property {@code component-container.after-init.operations.imports}, which
			 * by default contains the common imports of the code executor and the value of the property
			 * {@code component-container.after-init.operations.additional-imports}.
			 */
			public static final String AFTER_INIT = "component-container.after-init.operations";

		}

		/**
		 * The default configuration of the component containers.
		 */
		public static abstract class Default {

			private static Map<String, String> FILE_NAME;
			private final static Map<String, Object> VALUES;
			private static Collection<Map<?, ?>> ADDITIONAL_VALUES;

			static {
				Map<String, Object> defaultValues = new HashMap<>();

				defaultValues.put(Configuration.Key.AFTER_INIT + CodeExecutor.Configuration.Key.PROPERTIES_FILE_IMPORTS_SUFFIX,
					"${"+ CodeExecutor.Configuration.Key.COMMON_IMPORTS + "}" + IterableObjectHelper.getDefaultValuesSeparator() +
					"${"+ Configuration.Key.AFTER_INIT + ".additional-imports}" + IterableObjectHelper.getDefaultValuesSeparator() +
					Arrays.class.getName() + IterableObjectHelper.getDefaultValuesSeparator() +
					SearchResult.class.getName() + IterableObjectHelper.getDefaultValuesSeparator()
				);
				defaultValues.put(
					Configuration.Key.AFTER_INIT + CodeExecutor.Configuration.Key.PROPERTIES_FILE_EXECUTOR_NAME_SUFFIX,
					ComponentContainer.class.getPackage().getName() + ".AfterInitOperationsExecutor"
				);

				FILE_NAME = new ConcurrentHashMap<>();
				FILE_NAME.put("file-name", "burningwave.properties");
				VALUES = Collections.unmodifiableMap(defaultValues);
				ADDITIONAL_VALUES = ConcurrentHashMap.newKeySet();
			}

			/**
			 * Sets the name of the configuration files of the singleton container returned by
			 * {@link ComponentContainer#getInstance()}, which is {@code burningwave.properties} by default. It must be
			 * called before the singleton container is created.
			 *
			 * @param name the name of the configuration files
			 * @throws IllegalArgumentException if the name is {@code null} or empty
			 * @throws UnsupportedOperationException if the singleton container has already been created
			 */
			public static void setFileName(String name) {
				if (name == null || name.isEmpty()) {
					throw new IllegalArgumentException("The name of the configuration file cannot be empty");
				}
				try {
					FILE_NAME.put("file-name", name);
				} catch (UnsupportedOperationException exc) {
					throw new UnsupportedOperationException("Cannot set file name after that the " + StaticComponentContainer.class.getSimpleName() + " class has been initialized");
				}
			}

			/**
			 * Adds configuration maps that are merged with the configuration files, or with the configuration map, of
			 * the containers created from now on and of those reinitialized through
			 * {@link ComponentContainer#reInit()}. The maps are merged according to their
			 * {@code priority-of-this-configuration} property, as the files are.
			 *
			 * @param configurations the configuration maps to add
			 * @throws IllegalArgumentException if no map is passed or a map is {@code null}
			 */
			public static void add(Map<?, ?>... configurations) {
				if (configurations == null || configurations.length < 1) {
					throw new IllegalArgumentException("Configuration map cannot be null");
				}
				for (Map<?, ?> configuration : configurations) {
					if (configuration == null) {
						throw new IllegalArgumentException("Configuration map cannot be null");
					}
					ADDITIONAL_VALUES.add(new LinkedHashMap<>(configuration));
				}
			}
		}
	}

	private static Collection<ComponentContainer> instances;
	private Map<Class<?>, Component> components;
	private Supplier<Map<?, ?>> propertySupplier;
	private Properties config;
	private boolean isUndestroyable;
	private Consumer<ComponentContainer> preAfterInitCall;
	private QueuedTaskExecutor.Task afterInitTask;
	private String instanceId;

	static {
		instances = ConcurrentHashMap.newKeySet();
	}

	ComponentContainer(Supplier<Map<?, ?>> propertySupplier) {
		this.instanceId = getId();
		this.propertySupplier = propertySupplier;
		this.config = new Properties();
		checkAndListenTo(GlobalProperties);
		checkAndListenTo(this.config);
		instances.add(this);
	}

	/**
	 * Creates a component container configured through all the files with the given name found in the class paths, by
	 * the class loader of this class and by the context class loader of the current thread. The files are merged
	 * according to their {@code priority-of-this-configuration} property: the values of a file with a higher priority
	 * override those of a file with a lower one, and the property becomes mandatory when there is more than one file.
	 *
	 * @param configFileName the name of the configuration files
	 * @return the new component container
	 */
	public final static ComponentContainer create(String configFileName) {
		try {
			return new ComponentContainer(() -> {
				try {
					Set<java.lang.ClassLoader> classLoaders = new HashSet<>();
					classLoaders.add(ComponentContainer.class.getClassLoader());
					classLoaders.add(Thread.currentThread().getContextClassLoader());
					java.util.Properties config = io.github.toolfactory.jvm.util.Properties.loadFromResourcesAndMerge(
						configFileName,
						"priority-of-this-configuration",
						classLoaders,
						!Configuration.Default.ADDITIONAL_VALUES.isEmpty() ? Configuration.Default.ADDITIONAL_VALUES.toArray(new Map[Configuration.Default.ADDITIONAL_VALUES.size()]) : null
					);
					if (config.isEmpty()) {
						ManagedLoggerRepository.logInfo(ComponentContainer.class::getName, "No custom properties found for file {}", configFileName);
					}
					return config;
				} catch (Throwable exc) {
					return Driver.throwException(exc);
				}
			}).init();
		} catch (Throwable exc){
			ManagedLoggerRepository.logError(() -> ComponentContainer.class.getName(), "Exception while creating  " + ComponentContainer.class.getSimpleName() , exc);
			return Driver.throwException(exc);
		}
	}

	/**
	 * Creates a component container configured through a map of properties instead of configuration files.
	 *
	 * @param properties the configuration properties of the new container: they can be {@code null}
	 * @return the new component container
	 */
	public final static ComponentContainer create(Map<?, ?> properties) {
		try {
			return new ComponentContainer(() -> {
				try {
					Map<?, ?>[] configurations = !Configuration.Default.ADDITIONAL_VALUES.isEmpty() ? Configuration.Default.ADDITIONAL_VALUES.toArray(new Map[Configuration.Default.ADDITIONAL_VALUES.size() + 1]) : new Map[1];
					configurations[configurations.length - 1] = properties;
					return io.github.toolfactory.jvm.util.Properties.loadFromResourcesAndMerge(
						"///",
						"priority-of-this-configuration",
						null,
						configurations
					);
				} catch (IOException | ParseException exc) {
					return Driver.throwException(exc);
				}
			}).init();
		} catch (Throwable exc){
			ManagedLoggerRepository.logError(() -> ComponentContainer.class.getName(), "Exception while creating  " + ComponentContainer.class.getSimpleName() , exc);
			return Driver.throwException(exc);
		}
	}

	/**
	 * Creates a component container without configuration files nor configuration map: its configuration contains only
	 * the values of the {@link StaticComponentContainer#GlobalProperties GlobalProperties}, the maps added through
	 * {@link Configuration.Default#add(Map...)} and the default values of the components.
	 *
	 * @return the new component container
	 */
	public final static ComponentContainer create() {
		return create((Map<?, ?>)null);
	}

	private ComponentContainer init() {
		this.components = null;
		Properties config = new Properties();
		TreeMap<Object, Object> defaultProperties = new TreeMap<>();
		defaultProperties.putAll(Configuration.Default.VALUES);
		defaultProperties.putAll(CodeExecutor.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(PathHelper.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(JavaMemoryCompiler.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(ClassFactory.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(ByteCodeHunter.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(ClassHunter.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(ClassPathHunter.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(ClassPathScanner.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(ClassPathHelper.Configuration.DEFAULT_VALUES);
		defaultProperties.putAll(PathScannerClassLoader.Configuration.DEFAULT_VALUES);

		config.putAll(GlobalProperties);
		Optional.ofNullable(propertySupplier.get()).ifPresent(customConfig -> config.putAll(customConfig));
		for (Map.Entry<Object, Object> defVal : defaultProperties.entrySet()) {
			config.putIfAbsent(defVal.getKey(), defVal.getValue());
		}

		Synchronizer.execute(getMutexForComponentsId(), () -> {
			IterableObjectHelper.refresh(this.config, config);
		});

		logConfigProperties();
		return this;
	}

	private ComponentContainer setAndlaunchAfterInitTask() {
		if (config.getProperty(Configuration.Key.AFTER_INIT) != null) {
			Synchronizer.execute(getMutexForComponentsId(), () -> {
				this.afterInitTask = BackgroundExecutor.createTask(task -> {
					if (preAfterInitCall != null) {
						preAfterInitCall.accept(this);
					}
					Collection<QueuedTaskExecutor.TaskAbst<?, ?>> tasks = resolveProperty(this.config, Configuration.Key.AFTER_INIT, null);
					if (tasks != null) {
						for (QueuedTaskExecutor.TaskAbst<?, ?> iteratedTask : tasks) {
							iteratedTask.waitForFinish();
						}
					}
					this.afterInitTask = null;
				}).submit();
			});
		}
		return this;
	}

	private Map<Class<?>, Component> checkAndInitComponentMapAndAfterInitTask() {
		if (this.components == null) {
			Synchronizer.execute(getMutexForComponentsId(), () -> {
				if (this.components == null) {
					this.components = new ConcurrentHashMap<>();
					setAndlaunchAfterInitTask();
				}
			});
		}
		return this.components;
	}

	/**
	 * Waits for the end of the operations of the {@link Configuration.Key#AFTER_INIT} property: if the container has
	 * not been initialized yet, it initializes it, which starts those operations.
	 *
	 * @return this container
	 */
	public ComponentContainer waitForAfterInitTask() {
		if (!waitForAfterInitTaskIfNotNull()) {
			//Ensure that component map was initialized and that the after init task was launched
			executeOnComponentMap(components -> {
				//Testing that component map is not null
				components.getClass();
			});
			waitForAfterInitTaskIfNotNull();
		}
		return this;
	}

	private boolean waitForAfterInitTaskIfNotNull() {
		QueuedTaskExecutor.Task afterInitTask = this.afterInitTask;
		if (afterInitTask != null) {
			return afterInitTask.waitForFinish() != null;
		}
		return false;
	}

	/**
	 * Sets an operation that the background task of the {@link Configuration.Key#AFTER_INIT} property executes before
	 * the operations of that property. Set it before the container is initialized, that is before its first component
	 * is requested, otherwise the operation may not be executed.
	 *
	 * @param preAfterInitCall the operation, which receives this container
	 * @return this container
	 */
	public ComponentContainer preAfterInit(Consumer<ComponentContainer> preAfterInitCall) {
		this.preAfterInitCall = preAfterInitCall;
		return this;
	}

	/**
	 * Logs, with the info level, the configuration values of this container that are not in the
	 * {@link StaticComponentContainer#GlobalProperties GlobalProperties}.
	 */
	public void logConfigProperties() {
		Properties componentContainerConfig = new Properties();
		componentContainerConfig.putAll(this.config);
		componentContainerConfig.keySet().removeAll(GlobalProperties.keySet());
		ManagedLoggerRepository.logInfo(getClass()::getName,
			"\n\n\tConfiguration values for dynamic components:\n\n{}\n\n",
			componentContainerConfig.toPrettyString(2)
		);
	}

	ComponentContainer markAsUndestroyable() {
		this.isUndestroyable = true;
		return this;
	}

	/**
	 * Receives the changes of the {@link StaticComponentContainer#GlobalProperties GlobalProperties}, which it copies
	 * into the configuration of this container, and the changes of the configuration of this container, which it
	 * applies to the path scanner class loader when they concern its parent class loader or its check-file option. It
	 * is called by the {@link Properties} objects that this container listens to.
	 *
	 * @param properties the properties that changed
	 * @param event the kind of change
	 * @param key the key of the property that changed
	 * @param newValue the new value of the property
	 * @param oldValue the previous value of the property
	 */
	@Override
	public void processChangeNotification(Properties properties, Event event, Object key, Object newValue, Object oldValue) {
		executeOnComponentMap(components -> {
			if (properties == GlobalProperties) {
				if (event.name().equals(Event.PUT.name())) {
					config.put(key, newValue);
				} else if (event.name().equals(Event.REMOVE.name())) {
					config.remove(key);
				}
			} else if (properties == this.config) {
				if (event.name().equals(Event.PUT.name())) {
					if (key instanceof String) {
						String keyAsString = (String)key;
						if (keyAsString.equals(PathScannerClassLoader.Configuration.Key.PARENT_CLASS_LOADER)) {
							ClassLoader pathScannerClassLoader = (ClassLoader)components.get(ClassLoader.class);
							if (pathScannerClassLoader != null) {
								ClassLoaders.setAsParent(pathScannerClassLoader, resolveProperty(
									this.config,
									PathScannerClassLoader.Configuration.Key.PARENT_CLASS_LOADER
								));
							}
						} else if (keyAsString.equals(PathScannerClassLoader.Configuration.Key.SEARCH_CONFIG_CHECK_FILE_OPTION)) {
							ClassLoader pathScannerClassLoader = (ClassLoader)components.get(ClassLoader.class);
							if (pathScannerClassLoader != null) {
								Fields.setDirect(
									pathScannerClassLoader,
									"fileFilterAndProcessor",
									FileSystemItem.Criteria.forClassTypeFiles(
										IterableObjectHelper.resolveStringValue(
											ResolveConfig.forNamedKey(PathScannerClassLoader.Configuration.Key.SEARCH_CONFIG_CHECK_FILE_OPTION)
											.on(config)
										)
									)
								);
							}
						}
					}
				}
			}
		});
	}

	private String getMutexForComponentsId() {
		return instanceId + "_components";
	}

	/**
	 * Resets this container, as {@link #reset()} does, and then reloads its configuration from its configuration files
	 * or from its configuration map.
	 */
	public void reInit() {
		Synchronizer.execute(getMutexForComponentsId(), () -> {
			reset();
			init();
		});
	}

	/**
	 * Returns the singleton component container, which is created the first time that this method is called and is
	 * configured through the files named {@code burningwave.properties}, or with the name set through
	 * {@link Configuration.Default#setFileName(String)}, found in the class paths. The singleton container cannot be
	 * closed.
	 *
	 * @return the singleton component container
	 */
	public static ComponentContainer getInstance() {
		return Holder.getComponentContainerInstance();
	}

	/**
	 * Returns the value of a property of the configuration of this container as a string, with its placeholders
	 * resolved.
	 *
	 * @param propertyName the key of the property
	 * @return the value of the property, or {@code null} if it is not set
	 */
	public String getConfigProperty(String propertyName) {
		return IterableObjectHelper.resolveStringValue(ResolveConfig.forNamedKey(propertyName).on(config));
	}

	/**
	 * Returns the value of a property of the configuration of this container as a string, with its placeholders
	 * resolved: the default values are used for the property and for its placeholders when they are not in the
	 * configuration.
	 *
	 * @param propertyName the key of the property
	 * @param defaultValues the values used for the keys that are not in the configuration
	 * @return the value of the property, or {@code null} if it is not set
	 */
	public String getConfigProperty(String propertyName, Map<String, String> defaultValues) {
		return IterableObjectHelper.resolveStringValue(
			ResolveConfig.forNamedKey(propertyName).on(config).withDefaultValues(defaultValues)
		);
	}

	/**
	 * Sets a property of the configuration of this container: the components that listen to the configuration receive
	 * the change.
	 *
	 * @param propertyName the key of the property
	 * @param propertyValue the new value of the property
	 * @return the previous value of the property, or {@code null} if it was not set
	 */
	public Object setConfigProperty(String propertyName, Object propertyValue) {
		return config.put(propertyName, propertyValue);
	}

	/**
	 * Removes a property from the configuration of this container.
	 *
	 * @param propertyName the key of the property
	 * @return the value of the removed property, or {@code null} if it was not set
	 */
	public Object removeConfigProperty(String propertyName) {
		return config.remove(propertyName);
	}

	@Override
	public <I, T extends Component> T getOrCreate(Class<I> cls, Supplier<I> componentSupplier) {
		return executeOnComponentMap(components -> {
			T component = (T)components.get(cls);
			if (component != null) {
				return component;
			}
			return Synchronizer.execute(getMutexForComponentsId() + "_" + cls.getName(), () -> {
				T componentTemp;
				if ((componentTemp = (T)components.get(cls)) == null) {
					components.put(cls, componentTemp = (T)componentSupplier.get());
				}
				return componentTemp;
			});
		});
	}

	private void executeOnComponentMap(Consumer<Map<Class<?>, Component>> executor) {
		Map<Class<?>, Component> components = this.components;
		try {
			executor.accept(components);
		} catch (NullPointerException exc) {
			if (components != null) {
				throw exc;
			}
			executor.accept(checkAndInitComponentMapAndAfterInitTask());
		}
	}

	private <T> T executeOnComponentMap(Function<Map<Class<?>, Component>, T> executor) {
		Map<Class<?>, Component> components = this.components;
		try {
			return executor.apply(components);
		} catch (NullPointerException exc) {
			if (components != null) {
				throw exc;
			}
			return executor.apply(checkAndInitComponentMapAndAfterInitTask());
		}
	}

	@Override
	public org.burningwave.core.classes.PathScannerClassLoader getPathScannerClassLoader() {
		return getOrCreate(
			ClassLoader.class,
			() -> {
				return new ComponentContainer.ClassLoader(this);
			}
		);
	}

	@Override
	public ClassFactory getClassFactory() {
		return getOrCreate(ClassFactory.class, () ->
			ClassFactory.create(
				getByteCodeHunter(),
				() -> getClassPathHunter(),
				getJavaMemoryCompiler(),
				getPathHelper(),
				getClassPathHelper(),
				(Supplier<?>)() -> resolveProperty(
					this.config, ClassFactory.Configuration.Key.DEFAULT_CLASS_LOADER
				),
				config
			)
		);
	}

	@Override
	public CodeExecutor getCodeExecutor() {
		return getOrCreate(CodeExecutor.class, () ->
			CodeExecutor.create(
				() -> getClassFactory(),
				getPathHelper(),
				config
			)
		);
	}

	@Override
	public JavaMemoryCompiler getJavaMemoryCompiler() {
		return getOrCreate(JavaMemoryCompiler.class, () ->
			JavaMemoryCompiler.create(
				getPathHelper(),
				getClassPathHelper(),
				config
			)
		);
	}

	@Override
	public ClassHunter getClassHunter() {
		return getOrCreate(ClassHunter.class, () -> {
			return ClassHunter.create(
				getPathHelper(),
				(Supplier<?>)() -> resolveProperty(
					this.config,
					ClassHunter.Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER
				),
				config
			);
		});
	}

	@Override
	public ClassPathHelper getClassPathHelper() {
		return getOrCreate(ClassPathHelper.class, () ->
			ClassPathHelper.create(
				getClassPathHunter(),
				config
			)
		);
	}

	@Override
	public ClassPathHunter getClassPathHunter() {
		return getOrCreate(ClassPathHunter.class, () ->
			ClassPathHunter.create(
				getPathHelper(),
				(Supplier<?>)() -> resolveProperty(
					this.config,
					ClassPathHunter.Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER
				),
				config
			)
		);
	}

	@Override
	public ByteCodeHunter getByteCodeHunter() {
		return getOrCreate(ByteCodeHunter.class, () ->
			ByteCodeHunter.create(
				getPathHelper(),
				(Supplier<?>)() -> resolveProperty(
					this.config,
					ByteCodeHunter.Configuration.Key.DEFAULT_PATH_SCANNER_CLASS_LOADER
				),
				config
			)
		);
	}

	@Override
	public FunctionalInterfaceFactory getFunctionalInterfaceFactory() {
		return getOrCreate(FunctionalInterfaceFactory.class, () ->
			FunctionalInterfaceFactory.create(
				getClassFactory()
			)
		);
	}

	@Override
	public PathHelper getPathHelper() {
		return getOrCreate(PathHelper.class, () ->
			PathHelper.create(
				config
			)
		);
	}

	/**
	 * Resolves a property of the configuration of this container into an object: see
	 * {@link #resolveProperty(Map, String, Map)}.
	 *
	 * @param <T> the type of the object
	 * @param properties not used: the property is always read from the configuration of this container
	 * @param configKey the key of the property
	 * @return the object that the property resolves to
	 */
	public <T> T resolveProperty(Map<?, ?> properties, String configKey) {
		return resolveProperty(properties, configKey, null);
	}

	/**
	 * Resolves a property of the configuration of this container into an object:
	 * <ul>
	 * <li>if its value is a string, it is the source code of a supplier that the {@link CodeExecutor} of this container
	 * executes, passing it this container as the first element of the {@code parameter} array: the method returns the
	 * result of the code;</li>
	 * <li>if its value is a {@link Function}, the method returns a {@link Supplier} that applies the function to this
	 * container;</li>
	 * <li>otherwise, the method returns the value itself.</li>
	 * </ul>
	 *
	 * @param <T> the type of the object
	 * @param properties not used: the property is always read from the configuration of this container
	 * @param configKey the key of the property
	 * @param defaultValues the values used for the property and for its placeholders when they are not in the
	 * configuration: they can be {@code null}
	 * @return the object that the property resolves to
	 */
	public <T> T resolveProperty(Map<?, ?> properties, String configKey, Map<?, ?> defaultValues) {
		T object = IterableObjectHelper.resolveValue(ResolveConfig.forNamedKey(configKey).on(config).withDefaultValues(defaultValues));
		if (object instanceof String) {
			ExecuteConfig.ForProperties executeConfig = ExecuteConfig.fromDefaultProperties()
			.setPropertyName(configKey)
			.withParameter(this)
			.useAsParentClassLoader(Classes.getClassLoader(Executable.class))
			.setClassRepositoriesWhereToSearchNotFoundClassesDuringLoading(new HashSet<>());
			if (defaultValues != null) {
				executeConfig.withDefaultPropertyValues(defaultValues);
			}
			return getCodeExecutor().execute(
				executeConfig
			);
		} else if (object instanceof Function) {
			return (T)(Supplier<?>)() -> ((Function<ComponentSupplier, ?>)object).apply(this);
		} else {
			return object;
		}
	}

	/**
	 * Resets this container: it clears its caches, as {@link #clear()} does, and replaces its components with new ones,
	 * which are created again when they are requested. The previous components are closed in a background task.
	 *
	 * @return this container
	 */
	public ComponentContainer reset() {
		clear();
		return executeOnComponentMap(components -> {
			waitForAfterInitTaskIfNotNull();
			Synchronizer.execute(getMutexForComponentsId(), () -> {
				this.components = new ConcurrentHashMap<>();
			});
			if (!components.isEmpty()) {
				BackgroundExecutor.createTask(task -> {
					AtomicReference<ClassLoader> classLoaderWrapper = new AtomicReference<>();
					IterableObjectHelper.deepClear(components, (type, component) -> {
						if (!(component instanceof ClassLoader)) {
							component.close();
						} else {
							classLoaderWrapper.set(((ClassLoader)component));
						}
					});
					ClassLoader classLoader = classLoaderWrapper.get();
					if (classLoader != null) {
						classLoader.unregister(this, true, true);
					}
				},Thread.MIN_PRIORITY).submit();
			}
			return this;
		});

	}

	/**
	 * Resets all the component containers that are not closed, as {@link #reset()} does: the exceptions are logged and
	 * do not stop the loop.
	 */
	public static void resetAll() {
		for (ComponentContainer componentContainer : instances) {
			try {
				componentContainer.reset();
			} catch (Throwable exc) {
				ManagedLoggerRepository.logError(
					ComponentContainer.class::getName,
					"Exception occurred while executing reset on {}",
					exc,
					componentContainer.toString()
				);
			}
		}
	}

	void close(boolean force) {
		if (force || !isUndestroyable) {
			instances.remove(this);
			closeResources(() -> instanceId == null, task -> {
				checkAndUnregister(GlobalProperties);
				checkAndUnregister(config);
				reset();
				components = null;
				propertySupplier = null;
				config = null;
				instanceId = null;
			});
		} else {
			Driver.throwException("Could not close singleton instance {}", Holder.INSTANCE);
		}
	}

	/**
	 * Closes this container: it stops listening to the configuration changes, resets itself, as {@link #reset()} does,
	 * and releases its resources in a background task.
	 * <p>
	 * The singleton returned by {@link #getInstance()} cannot be closed: in that case this method throws an
	 * {@link Exception}, even though it does not declare it.
	 */
	@Override
	public void close() {
		close(false);
	}

	static void closeAll() {
		boolean clearCache = !instances.isEmpty();
		for (ComponentContainer componentContainer : instances) {
			try {
				componentContainer.close(true);
			} catch (Throwable exc) {
				ManagedLoggerRepository.logError(() -> ComponentContainer.class.getName(), "Exception occurred while closing " + componentContainer, exc);
			}
		}
		if (clearCache) {
			Cache.clear(false);
		}
	}

	/**
	 * Clears the caches of this container closing the search results of its hunters and the class retrievers of its
	 * class factory, and resets the cached {@link FileSystemItem} objects: see
	 * {@link #clear(boolean, boolean, boolean)}.
	 */
	@Override
	public void clear() {
		clear(true, true, true);
	}

	@Override
	public void clear(boolean closeHuntersResults, boolean closeClassRetrievers, boolean clearFileSystemItemReferences) {
		if (closeHuntersResults) {
			closeHuntersSearchResults();
		}
		resetClassFactory(closeClassRetrievers);
		if (!closeHuntersResults && !closeClassRetrievers) {
			waitForAfterInitTaskIfNotNull();
		}
		Cache.clear(true, Cache.pathForFileSystemItems);
		if (clearFileSystemItemReferences) {
			Cache.pathForFileSystemItems.iterateParallel((path, fileSystemItem) -> {
				fileSystemItem.reset();
			});
		}
	}

	/**
	 * Clears the caches of all the component containers, closing the search results of their hunters and the class
	 * retrievers of their class factories, and resets the cached {@link FileSystemItem} objects: see
	 * {@link #clearAll(boolean, boolean, boolean)}.
	 */
	public static void clearAll() {
		clearAll(true, true, true);
	}

	/**
	 * Clears the caches of all the component containers and resets the cached {@link FileSystemItem} objects: see
	 * {@link #clearAll(boolean, boolean, boolean)}.
	 *
	 * @param closeHuntersResults if {@code true}, closes the search results of the hunters of each container
	 * @param closeClassRetrievers if {@code true}, closes the class retrievers of the class factory of each container
	 */
	public static void clearAll(boolean closeHuntersResults, boolean closeClassRetrievers) {
		clearAll(closeHuntersResults, closeClassRetrievers, true);
	}

	/**
	 * Clears the caches of all the component containers: for each container it waits for the end of the operations of
	 * the {@link Configuration.Key#AFTER_INIT} property, closes the search results of the hunters if requested and
	 * resets the class factory. Then it clears the caches of the global {@link StaticComponentContainer#Cache Cache}
	 * component, except the one of the {@link FileSystemItem} objects.
	 *
	 * @param closeHuntersResults if {@code true}, closes the search results of the hunters of each container
	 * @param closeClassRetrievers if {@code true}, closes the class retrievers of the class factory of each container
	 * @param clearFileSystemItemReferences if {@code true}, also resets the cached {@link FileSystemItem} objects
	 */
	public synchronized static void clearAll(boolean closeHuntersResults, boolean closeClassRetrievers, boolean clearFileSystemItemReferences) {
		for (ComponentContainer componentContainer : instances) {
			componentContainer.waitForAfterInitTaskIfNotNull();
			if (closeHuntersResults) {
				componentContainer.closeHuntersSearchResults();
			}
			componentContainer.resetClassFactory(closeClassRetrievers);
		}
		Cache.clear(true, Cache.pathForFileSystemItems);
		if (clearFileSystemItemReferences) {
			Cache.pathForFileSystemItems.iterateParallel((path, fileSystemItem) -> {
				fileSystemItem.reset();
			});
		}
	}

	@Override
	public void resetClassFactory(boolean closeClassRetrievers) {
		executeOnComponentMap(components -> {
			waitForAfterInitTaskIfNotNull();
			ClassFactory classFactory = (ClassFactory)components.get(ClassFactory.class);
			if (classFactory != null) {
				classFactory.reset(closeClassRetrievers);
			}
		});
	}

	@Override
	public void closeHuntersSearchResults() {
		executeOnComponentMap(components -> {
			waitForAfterInitTaskIfNotNull();
			ClassPathScanner.Abst<?, ?, ?> hunter = (ClassPathScanner.Abst<?, ?, ?>)components.get(ByteCodeHunter.class);
			if (hunter != null) {
				hunter.closeSearchResults();
			}
			 hunter = (ClassPathScanner.Abst<?, ?, ?>)components.get(ClassHunter.class);
			if (hunter != null) {
				hunter.closeSearchResults();
			}
			hunter = (ClassPathScanner.Abst<?, ?, ?>)components.get(ClassPathHunter.class);
			if (hunter != null) {
				hunter.closeSearchResults();
			}
		});
	}


	private static class Holder {
		private static final ComponentContainer INSTANCE;

		static {
			Configuration.Default.FILE_NAME = Collections.unmodifiableMap(Configuration.Default.FILE_NAME);
			INSTANCE = ComponentContainer.create(Configuration.Default.FILE_NAME.get("file-name")).markAsUndestroyable();
		}

		private static ComponentContainer getComponentContainerInstance() {
			return INSTANCE;
		}
	}

	/**
	 * Tells whether this container has been closed.
	 *
	 * @return {@code true} if this container has been closed
	 */
	public boolean isClosed() {
		return !instances.contains(this);
	}


	private static class ClassLoader extends org.burningwave.core.classes.PathScannerClassLoader {
		private ComponentContainer componentContainer;
		private Map<Class<?>, Component> components;


		static {
	        ClassLoader.registerAsParallelCapable();
	    }


		ClassLoader(
			ComponentContainer componentContainer
		) {
			super(
				componentContainer.resolveProperty(
					componentContainer.config,
					PathScannerClassLoader.Configuration.Key.PARENT_CLASS_LOADER
				),
				componentContainer.getPathHelper(),
				FileSystemItem.Criteria.forClassTypeFiles(
					IterableObjectHelper.resolveStringValue(
						ResolveConfig.forNamedKey(PathScannerClassLoader.Configuration.Key.SEARCH_CONFIG_CHECK_FILE_OPTION)
						.on(componentContainer.config)
					)
				)
			);
			this.components = componentContainer.components;
			this.componentContainer = componentContainer;
			register(componentContainer);
		}


		@Override
		public synchronized boolean unregister(Object client, boolean close, boolean markAsCloseable) {
			boolean closeCalled = super.unregister(client, close, markAsCloseable);
			if ((!isClosed || !closeCalled) && markAsCloseable) {
				Map<Class<?>, Component> components = this.components;
				ComponentContainer componentContainer = this.componentContainer;
				if (components == null || componentContainer == null) {
					if (!isClosed) {
						throw new IllegalStateException(Strings.compile("components map is null but {} is not closed", this));
					}
					return isClosed;
				}
				closeCalled = Synchronizer.execute(
					componentContainer.getMutexForComponentsId(),
					() -> {
						ClassLoader cL = (ClassLoader)components.remove(ClassLoader.class);
						if (cL != null) {
							if (cL != this) {
								throw new IllegalStateException(Strings.compile("{} is not the same instance of {} in the components map", this, cL));
							}
							return super.unregister(componentContainer, close, markAsCloseable);
						}
						return false;
					}
				);
			}
			return isClosed || closeCalled;
		}

		@Override
		protected Task closeResources() {
			return closeResources(
				ComponentContainer.ClassLoader.class.getName() + "@" + System.identityHashCode(this),
				() ->
					this.componentContainer == null,
				task -> {
					super.closeResources().waitForFinish();
					components = null;
					componentContainer = null;
					if (this.getClass().equals(ClassLoader.class)) {
						ManagedLoggerRepository.logInfo(getClass()::getName, "ClassLoader {} successfully closed", this);
					}
				}
			);
		}
	}
}
