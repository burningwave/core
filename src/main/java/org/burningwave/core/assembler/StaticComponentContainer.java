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



import java.io.IOException;
import java.io.InputStream;
import java.text.ParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import org.burningwave.core.Component;
import org.burningwave.core.ManagedLogger;
import org.burningwave.core.classes.MemoryClassLoader;
import org.burningwave.core.concurrent.TasksMonitorer;
import org.burningwave.core.function.Executor;
import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;
import org.burningwave.core.iterable.Properties;
import org.burningwave.core.iterable.Properties.Event;


/**
 * The static component container: its static fields hold the components shared by the whole application, such as the
 * {@link #BackgroundExecutor}, the {@link #Fields}, {@link #Methods} and {@link #Constructors} components or the
 * {@link #Driver}, which are created when this class is initialized. Use them through a static import:
 * <pre>{@code
 * import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
 * import static org.burningwave.core.assembler.StaticComponentContainer.Fields;
 *
 * String value = Fields.getDirect(object, "privateField");
 * ManagedLoggerRepository.logInfo(getClass()::getName, "Value: {}", value);
 * }</pre>
 * <p>
 * The configuration of the components, the {@link #GlobalProperties}, is read from all the files named
 * {@code burningwave.static.properties}, or with the name set through
 * {@link Configuration.Default#setFileName(String)}, found in the class paths by the class loader of this class and by
 * the context class loader of the current thread. The files, and the maps added through
 * {@link Configuration.Default#add(Map...)}, are merged according to their {@code priority-of-this-configuration}
 * property: the values of a file with a higher priority override those of a file with a lower one, and the property
 * becomes mandatory when there is more than one file. The keys that are not set take their default values. Some of the
 * properties are:
 * <ul>
 * <li>{@code jvm.driver.type} and {@code jvm.driver.init}, which choose the {@link #Driver};</li>
 * <li>{@code background-executor.*}, which configure the queues of the {@link #BackgroundExecutor} and the monitoring
 * of its tasks;</li>
 * <li>{@code thread-supplier.*}, which configure the threads of the {@link #ThreadSupplier} and cannot be changed after
 * the initialization;</li>
 * <li>{@code managed-logger.repository}, the class of the {@link #ManagedLoggerRepository}: by default
 * {@code autodetect}, which uses SLF4J if it is in the class path;</li>
 * <li>{@code modules.export-all-to-all}, which, from Java 9 and by default, exports all the packages of all the modules
 * to all the modules during the initialization;</li>
 * <li>{@code resource-releaser.enabled}, {@code true} by default, which registers a shutdown hook that waits for the
 * tasks of the {@link #BackgroundExecutor}, closes the component containers and stops the threads of the library;</li>
 * <li>{@code banner.hide}, which hides the banner printed during the initialization.</li>
 * </ul>
 * All the properties and their default values are listed in the <a
 * href="https://burningwave.github.io/core/#static-components-configuration-file">configuration section</a> of the
 * documentation.
 */
public class StaticComponentContainer {
	/**
	 * The configuration of the static component container.
	 */
	public static abstract class Configuration {
		/**
		 * The keys of the configuration properties of the static component container, which are not public: see the
		 * documentation of {@link StaticComponentContainer} for the main ones.
		 */
		public static abstract class Key {

			private static final String GROUP_NAME_FOR_NAMED_ELEMENTS = "group-name-for-named-elements";
			private static final String BANNER_HIDE = "banner.hide";
			private static final String BANNER_FILE = "banner.file";
			private static final String BANNER_ADDITIONAL_INFORMATIONS_RETRIEVE_FROM_MANIFEST_FILE_OF = "banner.additonal-informations.retrieve-from-manifest-file-of";
			private static final String BANNER_ADDITIONAL_INFORMATIONS = "banner.additonal-informations";
			private static final String BACKGROUND_EXECUTOR_TASK_CREATION_TRACKING_ENABLED = "background-executor.task-creation-tracking.enabled";
			private static final String BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED = "background-executor.all-tasks-monitoring.enabled";
			private static final String BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_MINIMUM_ELAPSED_TIME_TO_CONSIDER_A_TASK_AS_PROBABLE_DEAD_LOCKED = "background-executor.all-tasks-monitoring.minimum-elapsed-time-to-consider-a-task-as-probable-dead-locked";
			private static final String BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_LOGGER_ENABLED = "background-executor.all-tasks-monitoring.logger.enabled";
			private static final String BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_INTERVAL = "background-executor.all-tasks-monitoring.interval";
			private static final String BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_PROBABLE_DEAD_LOCKED_TASKS_HANDLING_POLICY = "background-executor.all-tasks-monitoring.probable-dead-locked-tasks-handling.policy";
			private static final String JVM_DRIVER_TYPE = "jvm.driver.type";
			private static final String JVM_DRIVER_INIT = "jvm.driver.init";
			private static final String MODULES_EXPORT_ALL_TO_ALL = "modules.export-all-to-all";
			private static final String RESOURCE_RELEASER_ENABLED = "resource-releaser.enabled";
			private static final String SYNCHRONIZER_ALL_THREADS_MONITORING_ENABLED = "synchronizer.all-threads-monitoring.enabled";
			private static final String SYNCHRONIZER_ALL_THREADS_MONITORING_INTERVAL = "synchronizer.all-threads-monitoring.interval";

		}

		/**
		 * The default configuration of the static component container.
		 */
		public static abstract class Default {

			private static Map<String, String> FILE_NAME;
			private final static Map<String, Object> VALUES;
			private static Collection<Map<?, ?>> ADDITIONAL_VALUES;

			static {
				Map<String, Object> defaultValues =  new HashMap<>();

				defaultValues.put(
					Key.GROUP_NAME_FOR_NAMED_ELEMENTS,
					"Burningwave"
				);

				defaultValues.put(Key.BANNER_HIDE, false);

				defaultValues.put(Key.BANNER_FILE, "org/burningwave/banner.bwb");

				defaultValues.put(
					Key.SYNCHRONIZER_ALL_THREADS_MONITORING_ENABLED,
					false
				);

				defaultValues.put(
					Key.SYNCHRONIZER_ALL_THREADS_MONITORING_INTERVAL,
					90000
				);

				defaultValues.put(
					Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED,
					true
				);


				defaultValues.put(
					Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_MINIMUM_ELAPSED_TIME_TO_CONSIDER_A_TASK_AS_PROBABLE_DEAD_LOCKED,
					300000
				);

				defaultValues.put(
					Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_INTERVAL,
					30000
				);

				defaultValues.put(
					Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_PROBABLE_DEAD_LOCKED_TASKS_HANDLING_POLICY,
					"log only"
				);

				defaultValues.put(
					Key.BACKGROUND_EXECUTOR_TASK_CREATION_TRACKING_ENABLED,
					"${" + Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED +"}"
				);

				defaultValues.put(
					Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_LOGGER_ENABLED,
					false
				);

				defaultValues.put(
					Key.RESOURCE_RELEASER_ENABLED,
					true
				);

				defaultValues.put(
					Key.BANNER_ADDITIONAL_INFORMATIONS,
					"${Bundle-Vendor} ${Bundle-Name} ${Bundle-Version}"
				);

				defaultValues.put(
					Key.BANNER_ADDITIONAL_INFORMATIONS_RETRIEVE_FROM_MANIFEST_FILE_OF,
					"Burningwave Core"
				);

				if (io.github.toolfactory.jvm.Info.Provider.getInfoInstance().getVersion() > 8) {
					defaultValues.put(Key.MODULES_EXPORT_ALL_TO_ALL, true);
				}

				defaultValues.put(
					Key.JVM_DRIVER_INIT,
					false
				);

				FILE_NAME = new ConcurrentHashMap<>();
				FILE_NAME.put("file-name", "burningwave.static.properties");
				VALUES = Collections.unmodifiableMap(defaultValues);
				ADDITIONAL_VALUES = ConcurrentHashMap.newKeySet();
			}

			/**
			 * Sets the name of the configuration files of the static component container, which is
			 * {@code burningwave.static.properties} by default. It must be called before the
			 * {@link StaticComponentContainer} class is initialized, that is before any component of the library is
			 * used.
			 *
			 * @param name the name of the configuration files
			 * @throws IllegalArgumentException if the name is {@code null} or empty
			 * @throws UnsupportedOperationException if the {@link StaticComponentContainer} class has already been
			 * initialized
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
			 * Adds configuration maps that are merged with the configuration files of the static component container
			 * according to their {@code priority-of-this-configuration} property, as the files are. It must be called
			 * before the {@link StaticComponentContainer} class is initialized, that is before any component of the
			 * library is used.
			 *
			 * @param configurations the configuration maps to add
			 * @throws IllegalArgumentException if no map is passed or a map is {@code null}
			 * @throws UnsupportedOperationException if the {@link StaticComponentContainer} class has already been
			 * initialized
			 */
			public static void add(Map<?, ?>... configurations) {
				if (configurations == null || configurations.length < 1) {
					throw new IllegalArgumentException("Configuration map cannot be null");
				}
				try {
					for (Map<?, ?> configuration : configurations) {
						if (configuration == null) {
							throw new IllegalArgumentException("Configuration map cannot be null");
						}
						ADDITIONAL_VALUES.add(new LinkedHashMap<>(configuration));
					}
				} catch (UnsupportedOperationException exc) {
					throw new UnsupportedOperationException("Cannot add configuration map after that the " + StaticComponentContainer.class.getSimpleName() + " has been initialized");
				}
			}
		}
	}

	@SuppressWarnings("unused")
	private static final org.burningwave.core.iterable.Properties.Listener GlobalPropertiesListener;

	/**
	 * Executes tasks in background, in queues with different priorities: by default there are three queues, for the
	 * tasks with low, normal and high priority, configured through the {@code background-executor.*} properties.
	 */
	public static final org.burningwave.core.concurrent.QueuedTaskExecutor.Group BackgroundExecutor;
	/**
	 * Allocates and handles {@link java.nio.ByteBuffer} objects, and releases their memory.
	 */
	public static final org.burningwave.core.jvm.BufferHandler BufferHandler;
	/**
	 * Gets and sets the properties of objects through a path, such as {@code "data.items[1].name"}, accessing the
	 * fields first and then, if a field does not exist, the getter and setter methods.
	 */
	public static final org.burningwave.core.classes.FieldAccessor ByFieldOrByMethodPropertyAccessor;
	/**
	 * Gets and sets the properties of objects through a path, such as {@code "data.items[1].name"}, calling the getter
	 * and setter methods first and then, if a method does not exist, accessing the fields.
	 */
	public static final org.burningwave.core.classes.FieldAccessor ByMethodOrByFieldPropertyAccessor;
	/**
	 * The caches of the library, such as the ones of the file system items, of the contents of the paths and of the
	 * members found through reflection.
	 */
	public static final org.burningwave.core.Cache Cache;
	/**
	 * Utility methods for classes, such as retrieving the class loader or the byte code of a class.
	 */
	public static final org.burningwave.core.classes.Classes Classes;
	/**
	 * Utility methods for class loaders, such as changing the parent of a class loader, adding class paths to it or
	 * loading and defining classes in it.
	 */
	public static final org.burningwave.core.classes.Classes.Loaders ClassLoaders;
	//Since 9.4.0 (previous version is 9.3.6)
	/**
	 * The JVM driver, which allows to access fields, methods and constructors without the restrictions of the
	 * reflection API and of the module system.
	 * <p>
	 * If the {@code jvm.driver.type} property contains the name of a class, the driver is an instance of that class,
	 * created through its constructor without parameters and initialized if the {@code jvm.driver.init} property is
	 * {@code true}. Otherwise, if {@code jvm.driver.init} is {@code true}, it is the driver returned by
	 * {@link io.github.toolfactory.jvm.Driver.Factory#getNew()}, else the one returned by
	 * {@link io.github.toolfactory.jvm.Driver.Factory#getNewDynamic()}, which is the default.
	 */
	public static final io.github.toolfactory.jvm.Driver Driver;
	/**
	 * Finds and invokes the constructors of classes, also the ones that are not accessible.
	 */
	public static final org.burningwave.core.classes.Constructors Constructors;
	/**
	 * Handles the temporary folders and files of the library: it periodically deletes the ones left by the JVM
	 * processes that are no longer running.
	 */
	public static final org.burningwave.core.io.FileSystemHelper FileSystemHelper;
	/**
	 * Finds fields and reads and writes their values, also the ones of the fields that are not accessible.
	 */
	public static final org.burningwave.core.classes.Fields Fields;
	/**
	 * The configuration of the static components, read from the {@code burningwave.static.properties} files. Some
	 * changes made at runtime are applied to the components, for example the ones of the
	 * {@code managed-logger.repository} property or of the monitoring of the {@link #BackgroundExecutor} and of the
	 * {@link #Synchronizer}; changing the {@code thread-supplier.*} properties throws an exception. The changes are
	 * also copied into the configuration of the dynamic component containers.
	 */
	public static final org.burningwave.core.iterable.Properties GlobalProperties;
	/**
	 * Iterates collections, arrays and maps, also in parallel, and resolves the values of the properties of a map,
	 * placeholders included.
	 */
	public static final org.burningwave.core.iterable.IterableObjectHelper IterableObjectHelper;
	//Since 9.4.0
	/**
	 * Information about the running JVM, such as its version.
	 */
	public static final io.github.toolfactory.jvm.Info JVMInfo;
	/**
	 * The logger of the library, which writes to SLF4J if it is in the class path, otherwise to the standard output and
	 * error streams: see the {@code managed-logger.repository} property.
	 */
	public static final org.burningwave.core.ManagedLogger.Repository ManagedLoggerRepository;
	/**
	 * Finds the members of classes and retrieves information about the callers of a method.
	 */
	public static final org.burningwave.core.classes.Members Members;
	/**
	 * Finds and invokes the methods of classes, also the ones that are not accessible, through reflection or through
	 * method handles.
	 */
	public static final org.burningwave.core.classes.Methods Methods;
	/**
	 * Exports and opens the packages of the modules to other modules. It is {@code null} on Java 8.
	 */
	public static final org.burningwave.core.classes.Modules Modules; // null on JDK 8
	/**
	 * Utility methods for objects, such as conversions of values, identifiers and serialization.
	 */
	public static final org.burningwave.core.Objects Objects;
	/**
	 * Utility methods for paths, such as their normalization.
	 */
	public static final org.burningwave.core.Strings.Paths Paths;
	/**
	 * Retrieves the resources of the class loaders, such as files, streams and manifests.
	 */
	public static final org.burningwave.core.io.Resources Resources;
	/**
	 * Utility methods for source code, such as extracting the name of the class or the imports.
	 */
	public static final org.burningwave.core.classes.SourceCodeHandler SourceCodeHandler;
	/**
	 * Utility methods for streams, such as copying them, reading them into byte arrays, buffers and strings, or
	 * recognizing archives and class files from their content.
	 */
	public static final org.burningwave.core.io.Streams Streams;
	/**
	 * Utility methods for strings, such as replacing the {@code {}} placeholders of a message with values.
	 */
	public static final org.burningwave.core.Strings Strings;
	/**
	 * Executes code while holding a lock identified by a name, and monitors the state of all the threads.
	 */
	public static final org.burningwave.core.concurrent.Synchronizer Synchronizer;
	/**
	 * A copy of the system properties of the JVM, which can be refreshed: the values set through it are also set in the
	 * system properties.
	 */
	public static final org.burningwave.core.SystemProperties SystemProperties;
	/**
	 * Starts, stops and joins threads identified by a name, which execute an operation once or in a loop.
	 */
	public static final org.burningwave.core.concurrent.Thread.Holder ThreadHolder;
	/**
	 * Supplies the threads of the library from a pool of reusable threads, configured through the
	 * {@code thread-supplier.*} properties.
	 */
	public static final org.burningwave.core.concurrent.Thread.Supplier ThreadSupplier;

	static {
		try {
			long startTime = System.nanoTime();
			SystemProperties = org.burningwave.core.SystemProperties.getInstance();
			JVMInfo = io.github.toolfactory.jvm.Info.Provider.getInfoInstance();
			Strings = org.burningwave.core.Strings.create();
			Paths = org.burningwave.core.Strings.Paths.create();
			Objects = org.burningwave.core.Objects.create();
			Resources = new org.burningwave.core.io.Resources();
			Properties properties = new Properties();
			properties.putAll(org.burningwave.core.jvm.BufferHandler.Configuration.DEFAULT_VALUES);
			properties.putAll(org.burningwave.core.iterable.IterableObjectHelper.Configuration.DEFAULT_VALUES);
			properties.putAll(org.burningwave.core.ManagedLogger.Repository.Configuration.DEFAULT_VALUES);
			properties.putAll(org.burningwave.core.concurrent.Thread.Supplier.Configuration.DEFAULT_VALUES);
			properties.putAll(Configuration.Default.VALUES);
			Configuration.Default.FILE_NAME = Collections.unmodifiableMap(Configuration.Default.FILE_NAME);
			String configFileName = Configuration.Default.FILE_NAME.get("file-name");
			Configuration.Default.ADDITIONAL_VALUES = Collections.unmodifiableCollection(Configuration.Default.ADDITIONAL_VALUES);
			java.util.Properties propertiesFromConfigurationFile = loadProperties(configFileName, Configuration.Default.ADDITIONAL_VALUES);
			properties.putAll(propertiesFromConfigurationFile);
			adjustConfigurationValues(properties);
			GlobalPropertiesListener = new org.burningwave.core.iterable.Properties.Listener() {
				@Override
				public <K, V> void processChangeNotification(Properties config, org.burningwave.core.iterable.Properties.Event event, K key, V newValue, V previousValue) {

					if (key instanceof String) {
						String keyAsString = (String)key;
						if (event.name().equals(Event.PUT.name())) {
							if (keyAsString.startsWith("thread-supplier.")) {
								boolean calledByThreadSupplier = false;
								boolean mustThrowException = true;
								//Check that parameter has not modified by org.burningwave.core.concurrent.Thread.Supplier constructor
								for (StackTraceElement stackTraceElement : Thread.currentThread().getStackTrace()) {
									if (stackTraceElement.getClassName().equals(org.burningwave.core.concurrent.Thread.Supplier.class.getName())) {
										calledByThreadSupplier = true;
										if (stackTraceElement.getMethodName().equals("<init>")) {
											mustThrowException = false;
										}
									} else if (calledByThreadSupplier) {
										break;
									}
								}
								if (mustThrowException) {
									org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("The reconfiguration of property '{}' is not allowed", key);
								}
							} else if (keyAsString.equals(ManagedLogger.Repository.Configuration.Key.TYPE)) {
								ManagedLogger.Repository toBeReplaced = ManagedLoggerRepository;
								Fields.setStaticDirect(StaticComponentContainer.class, "ManagedLoggerRepository", ManagedLogger.Repository.create(config));
								toBeReplaced.close();
							} else if (keyAsString.startsWith(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED.substring(0, Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED.lastIndexOf(".")))) {
								if (keyAsString.equals(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED)) {
									if (!Objects.toBoolean(config.resolveValue(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED))) {
										BackgroundExecutor.stopAllTasksMonitoring();
									}
								} else {
									BackgroundExecutor.startAllTasksMonitoring(
										StaticComponentContainer.retrieveAllTasksMonitoringConfig()
									);
								}
							} else if (keyAsString.equals(Configuration.Key.BACKGROUND_EXECUTOR_TASK_CREATION_TRACKING_ENABLED)) {
								BackgroundExecutor.setTasksCreationTrackingFlag(
									Objects.toBoolean(
										config.resolveValue(
											Configuration.Key.BACKGROUND_EXECUTOR_TASK_CREATION_TRACKING_ENABLED
										)
									)
								);
							} else if (keyAsString.equals(Configuration.Key.SYNCHRONIZER_ALL_THREADS_MONITORING_ENABLED)) {
								if (Objects.toBoolean(config.resolveValue(Configuration.Key.SYNCHRONIZER_ALL_THREADS_MONITORING_ENABLED))) {
									Synchronizer.startAllThreadsMonitoring(
										Objects.toLong(
											config.resolveValue(
												Configuration.Key.SYNCHRONIZER_ALL_THREADS_MONITORING_INTERVAL
											)
										)
									);
								} else {
									Synchronizer.stopAllThreadsMonitoring();
								}
							} else if (keyAsString.equals(Configuration.Key.SYNCHRONIZER_ALL_THREADS_MONITORING_INTERVAL)) {
								Synchronizer.startAllThreadsMonitoring(
									Objects.toLong(
										config.resolveValue(
											Configuration.Key.SYNCHRONIZER_ALL_THREADS_MONITORING_INTERVAL
										)
									)
								);
							}
						}
					}

				}
			}.checkAndListenTo(GlobalProperties = properties);
			IterableObjectHelper = org.burningwave.core.iterable.IterableObjectHelper.create(GlobalProperties);
			String driverClassName = IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.JVM_DRIVER_TYPE));
			if (driverClassName != null) {
				Driver = Executor.get(() -> (io.github.toolfactory.jvm.Driver)StaticComponentContainer.class.getClassLoader().loadClass(
					driverClassName
				).getDeclaredConstructor().newInstance());
				if (Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.JVM_DRIVER_INIT)))) {
					Driver.init();
				}
			} else if (Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.JVM_DRIVER_INIT)))) {
				Driver = io.github.toolfactory.jvm.Driver.Factory.getNew();
			} else {
				Driver = io.github.toolfactory.jvm.Driver.Factory.getNewDynamic();
			}
			ThreadSupplier = org.burningwave.core.concurrent.Thread.Supplier.create(
				getName("ThreadSupplier"),
				GlobalProperties,
				true
			);
			ThreadHolder = org.burningwave.core.concurrent.Thread.Holder.create(ThreadSupplier, true);
			BackgroundExecutor = org.burningwave.core.concurrent.QueuedTaskExecutor.Group.create(
				"background-executor",
				getAndAdjustConfigurationForBackgroundExecutor()
			);
			Synchronizer = org.burningwave.core.concurrent.Synchronizer.create(
				Optional.ofNullable(IterableObjectHelper.resolveStringValue(onGlobalPropertiesforNamedKey(Configuration.Key.GROUP_NAME_FOR_NAMED_ELEMENTS))).map(nm -> nm + " - ").orElseGet(() -> "") + "Synchronizer",
				true
			);
			if (Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.BACKGROUND_EXECUTOR_TASK_CREATION_TRACKING_ENABLED)))) {
				BackgroundExecutor.setTasksCreationTrackingFlag(true);
			}
			ManagedLoggerRepository = ManagedLogger.Repository.create(GlobalProperties);
			if (!Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.BANNER_HIDE)))) {
				showBanner();
			}
			if (propertiesFromConfigurationFile.isEmpty()) {
				ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "No custom properties found for file {}", configFileName);
			}
			ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "Instantiated {}", ManagedLoggerRepository.getClass().getName());
			ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName,
				"\n\n\tConfiguration values for static components:\n\n{}\n\n",
				GlobalProperties.toPrettyString(2)
			);
			FileSystemHelper = org.burningwave.core.io.FileSystemHelper.create(getName("FileSystemHelper"));
			BufferHandler = org.burningwave.core.jvm.BufferHandler.create(GlobalProperties);
			Streams = org.burningwave.core.io.Streams.create();
			Classes = org.burningwave.core.classes.Classes.create();
			Cache = org.burningwave.core.Cache.create();
			Members = org.burningwave.core.classes.Members.create();
			Fields = org.burningwave.core.classes.Fields.create();
			Constructors = org.burningwave.core.classes.Constructors.create();
			Methods = org.burningwave.core.classes.Methods.create();
			ClassLoaders = org.burningwave.core.classes.Classes.Loaders.create();
			ByFieldOrByMethodPropertyAccessor = org.burningwave.core.classes.FieldAccessor.ByFieldOrByMethod.create();
			ByMethodOrByFieldPropertyAccessor = org.burningwave.core.classes.FieldAccessor.ByMethodOrByField.create();
			SourceCodeHandler = org.burningwave.core.classes.SourceCodeHandler.create();
			if (Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.RESOURCE_RELEASER_ENABLED)))) {
				Runtime.getRuntime().addShutdownHook(
					new Thread(() -> {
						org.burningwave.core.function.ThrowingRunnable<Throwable> closingOperations = () -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "... Waiting for all tasks ending");
								BackgroundExecutor.waitForTasksEnding(true, true);
							});
						};
						closingOperations = closingOperations.andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "Closing all component containers");
								ComponentContainer.closeAll();
							});
						});
						closingOperations = closingOperations.andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "Closing FileSystemHelper");
								FileSystemHelper.close();
							});
						});
						closingOperations = closingOperations.andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "... Waiting for all tasks ending before shutting down the BackgroundExecutor");
								BackgroundExecutor.waitForTasksEnding(true, true);
							});
						}).andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "Shutting down BackgroundExecutor");
								BackgroundExecutor.shutDown(false);
							});

						}).andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "Stopping all threads monitoring thread");
								Synchronizer.stopAllThreadsMonitoring(false);
							});
						}).andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "Closing ThreadHolder");
								ThreadHolder.close();
							});
						}).andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								ManagedLoggerRepository.logInfo(StaticComponentContainer.class::getName, "Shutting down ThreadSupplier");
								ThreadSupplier.shutDownAllThreads();
							});
						}).andThen(() -> {
							Executor.runAndIgnoreExceptions(() -> {
								MemoryClassLoader.DebugSupport.logAllInstancesInfo();
							});
						});

						Executor.runAndIgnoreExceptions(closingOperations);
					}, getName("Resource releaser"))
				);
			}
			ManagedLoggerRepository.logInfo(
				StaticComponentContainer.class::getName,
				"{} initialized in {} seconds",
				StaticComponentContainer.class.getName(),
				Double.valueOf(((double) (System.nanoTime() - startTime)) / 1_000_000_000).toString()
			);
			if (Objects.toBoolean(
					IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(
						Configuration.Key.SYNCHRONIZER_ALL_THREADS_MONITORING_ENABLED
					)
				)
			)) {
				Synchronizer.startAllThreadsMonitoring(
					Objects.toLong(
						IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.SYNCHRONIZER_ALL_THREADS_MONITORING_INTERVAL))
					)
				);
			}
			if (Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_ENABLED)))) {
				BackgroundExecutor.startAllTasksMonitoring(
					retrieveAllTasksMonitoringConfig()
				);
			}

			if (JVMInfo.getVersion() > 8) {
				Modules = org.burningwave.core.classes.Modules.create();
				if (Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.MODULES_EXPORT_ALL_TO_ALL)))) {
					try {
						Modules.exportAllToAll();
					} catch (Throwable exc) {
						ManagedLoggerRepository.logError(StaticComponentContainer.class::getName, "Unable to export all modules to all modules", exc);
					}
				}
			} else {
				Modules = null;
			}
		} catch (Throwable exc){
			exc.printStackTrace();
			throw new RuntimeException(exc);
		}

	}

	private static org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig.ForNamedKey onGlobalPropertiesforNamedKey(String key) {
		return org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig.forNamedKey(key).on(GlobalProperties);
	}

	private static void adjustConfigurationValues(Properties properties) {
		String defaultValuesSeparator = (String)org.burningwave.core.iterable.IterableObjectHelper.Configuration.DEFAULT_VALUES.get(
			org.burningwave.core.iterable.IterableObjectHelper.Configuration.Key.DEFAULT_VALUES_SEPERATOR
		);
		org.burningwave.core.iterable.IterableObjectHelper temporaryPropertyResolver = org.burningwave.core.iterable.IterableObjectHelper.create(properties);
		((org.burningwave.core.iterable.IterableObjectHelperImpl)temporaryPropertyResolver).checkAndUnregister(properties);
		String propertyValue = properties.getProperty(org.burningwave.core.iterable.IterableObjectHelper.Configuration.Key.PARELLEL_ITERATION_APPLICABILITY_OUTPUT_COLLECTION_ENABLED_TYPES);
		propertyValue = propertyValue.replace(defaultValuesSeparator, temporaryPropertyResolver.getDefaultValuesSeparator());
		properties.put(org.burningwave.core.iterable.IterableObjectHelper.Configuration.Key.PARELLEL_ITERATION_APPLICABILITY_OUTPUT_COLLECTION_ENABLED_TYPES, propertyValue);
		propertyValue = properties.getProperty(org.burningwave.core.ManagedLogger.Repository.Configuration.Key.WARN_LOGGING_DISABLED_FOR);
		propertyValue = propertyValue.replace(defaultValuesSeparator, temporaryPropertyResolver.getDefaultValuesSeparator());
		properties.put(org.burningwave.core.ManagedLogger.Repository.Configuration.Key.WARN_LOGGING_DISABLED_FOR, propertyValue);
	}

	private static Map<String, Object> getAndAdjustConfigurationForBackgroundExecutor() {
		if (IterableObjectHelper.resolveStringValues(
				ResolveConfig.forAllKeysThat((Predicate<String>)key ->
					key.matches("background-executor.queued-task-executor\\[\\d\\]\\.priority")
				).on(GlobalProperties)
			).isEmpty()
		) {
			GlobalProperties.put("background-executor.queued-task-executor[0].priority", Thread.MIN_PRIORITY);
			if (GlobalProperties.get("background-executor.queued-task-executor[0].name") == null) {
				GlobalProperties.put("background-executor.queued-task-executor[0].name", "Low priority tasks");
			}
			GlobalProperties.put("background-executor.queued-task-executor[1].priority", Thread.NORM_PRIORITY);
			if (GlobalProperties.get("background-executor.queued-task-executor[1].name") == null) {
				GlobalProperties.put("background-executor.queued-task-executor[1].name", "Normal priority tasks");
			}
			GlobalProperties.put("background-executor.queued-task-executor[2].priority", Thread.MAX_PRIORITY);
			if (GlobalProperties.get("background-executor.queued-task-executor[2].name") == null) {
				GlobalProperties.put("background-executor.queued-task-executor[2].name", "High priority tasks");
			}
		}
		Map<String, Object> configuration = IterableObjectHelper.resolveValues(
			ResolveConfig.forAllKeysThat((Predicate<String>)key ->
				key.startsWith("background-executor.")
			).on(GlobalProperties)
		);
		configuration.put("background-executor.thread-supplier", ThreadSupplier);
		configuration.put("background-executor.name", getName("BackgroundExecutor"));
		configuration.put("background-executor.daemon", true);
		configuration.put("background-executor.undestroyable-from-external", true);
		Map<String, Object> unvalidEntries = IterableObjectHelper.resolveValues(
			ResolveConfig.forAllKeysThat((Predicate<String>)key ->
				key.endsWith("].daemon")
			).on(GlobalProperties)
		);
		Iterator<Map.Entry<String, Object>> unvalidEntriesItr = unvalidEntries.entrySet().iterator();
		while (unvalidEntriesItr.hasNext()) {
			String key = unvalidEntriesItr.next().getKey();
			configuration.remove(key);
			GlobalProperties.remove(key);
		}
		return configuration;
	}


	private static java.util.Properties loadProperties(String fileName, Collection<Map<?, ?>> otherConfigurationValues) throws IOException, ParseException {
		Set<ClassLoader> classLoaders = new HashSet<>();
		classLoaders.add(StaticComponentContainer.class.getClassLoader());
		classLoaders.add(Thread.currentThread().getContextClassLoader());
		return io.github.toolfactory.jvm.util.Properties.loadFromResourcesAndMerge(
			fileName,
			"priority-of-this-configuration",
			classLoaders,
			!otherConfigurationValues.isEmpty() ? otherConfigurationValues.toArray(new Map[otherConfigurationValues.size()]) : null
		);
	}


	private static String getName(String simpleName) {
		return Optional.ofNullable(IterableObjectHelper.resolveStringValue(
			onGlobalPropertiesforNamedKey(Configuration.Key.GROUP_NAME_FOR_NAMED_ELEMENTS))
		).map(nm -> nm + " - ").orElseGet(() -> "") + simpleName;
	}

	private static final TasksMonitorer.Config retrieveAllTasksMonitoringConfig() {
		String probablyDeadLockedThreadsHandlingPolicy = IterableObjectHelper.resolveStringValue(
			onGlobalPropertiesforNamedKey(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_PROBABLE_DEAD_LOCKED_TASKS_HANDLING_POLICY)
		);
		return new TasksMonitorer.Config().setAllTasksLoggerEnabled(
			Objects.toBoolean(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_LOGGER_ENABLED)))
		).setInterval(
			Objects.toLong(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_INTERVAL)))
		).setMinimumElapsedTimeToConsiderATaskAsProbablyDeadLocked(
			Objects.toLong(IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.BACKGROUND_EXECUTOR_ALL_TASKS_MONITORING_MINIMUM_ELAPSED_TIME_TO_CONSIDER_A_TASK_AS_PROBABLE_DEAD_LOCKED)))
		).setMarkAsProbableDeadLocked(
			probablyDeadLockedThreadsHandlingPolicy
		).setTerminateProbableDeadLockedTasksOperation(
			probablyDeadLockedThreadsHandlingPolicy
		);
	}

	private static void showBanner() throws IOException {
		try (InputStream inputStream = Resources.getAsInputStream(
				IterableObjectHelper.resolveValue(onGlobalPropertiesforNamedKey(Configuration.Key.BANNER_FILE)),
			Component.class.getClassLoader(),
			Thread.currentThread().getContextClassLoader()
		).getValue()) {
			List<String> bannerList = Arrays.asList(
				Resources.getAsStringBuffer(
					inputStream
				).toString().split("-------------------------------------------------------------------------------------------------------------")
			);
			Collections.shuffle(bannerList);
			String banner = bannerList.get(new Random().nextInt(bannerList.size()));
			String additonalInformations = "";
			try {
				String additionalInformationsManifestImplementationTitle = IterableObjectHelper.resolveStringValue(
					org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig.forNamedKey(
						Configuration.Key.BANNER_ADDITIONAL_INFORMATIONS_RETRIEVE_FROM_MANIFEST_FILE_OF
					).on(GlobalProperties)
				);
				Collection<Map<String, String>> manifestAsMapByMainAttributes = Resources.getManifestAsMapByMainAttributes(
					attributes -> {
						return
							additionalInformationsManifestImplementationTitle.equals(attributes.getValue("Implementation-Title")) ||
							additionalInformationsManifestImplementationTitle.equals(
								attributes.getValue("Bundle-Vendor") + " " + attributes.getValue("Bundle-Name")
							);
					},
					Component.class.getClassLoader(),
					Thread.currentThread().getContextClassLoader()
				);
				if (!manifestAsMapByMainAttributes.isEmpty()) {
					additonalInformations = IterableObjectHelper.resolveStringValue(
						org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig.forNamedKey(Configuration.Key.BANNER_ADDITIONAL_INFORMATIONS)
						.on(GlobalProperties).withDefaultValues(
							manifestAsMapByMainAttributes.iterator().next()
						)
					);
				}
			} catch (Throwable exc) {

			}
			banner = banner.replace("${additonalInformations}", additonalInformations);
			System.out.println("\n" + banner);
		}
	}

}
