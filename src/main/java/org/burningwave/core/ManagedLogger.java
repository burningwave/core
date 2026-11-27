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
package org.burningwave.core;


import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Objects;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Supplier;

import org.burningwave.core.assembler.ComponentContainer;
import org.burningwave.core.classes.MemoryClassLoader;
import org.burningwave.core.classes.PathScannerClassLoader;
import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;
import org.burningwave.core.iterable.Properties.Event;


/**
 * An object that writes its logs through the {@link Repository} of the library, supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#ManagedLoggerRepository}, with the name of its class
 * as the name of the logger. The messages can contain {@code {}} placeholders, which are replaced by the arguments.
 */
public interface ManagedLogger {

	/**
	 * Logs a message at the trace level.
	 *
	 * @param message the message
	 */
	default void logTrace(String message) {
		ManagedLoggerRepository.logTrace(getClass()::getName, message);
	}

	/**
	 * Logs a message at the trace level, replacing its placeholders with the arguments.
	 *
	 * @param message the message
	 * @param arguments the values of the placeholders
	 */
	default void logTrace(String message, Object... arguments) {
		ManagedLoggerRepository.logTrace(getClass()::getName, message, arguments);
	}

	/**
	 * Logs a message at the debug level.
	 *
	 * @param message the message
	 */
	default void logDebug(String message) {
		ManagedLoggerRepository.logDebug(getClass()::getName, message);
	}

	/**
	 * Logs a message at the debug level, replacing its placeholders with the arguments.
	 *
	 * @param message the message
	 * @param arguments the values of the placeholders
	 */
	default void logDebug(String message, Object... arguments) {
		ManagedLoggerRepository.logDebug(getClass()::getName, message, arguments);
	}

	/**
	 * Logs a message at the info level.
	 *
	 * @param message the message
	 */
	default void logInfo(String message) {
		ManagedLoggerRepository.logInfo(getClass()::getName, message);
	}

	/**
	 * Logs a message at the info level, replacing its placeholders with the arguments.
	 *
	 * @param message the message
	 * @param arguments the values of the placeholders
	 */
	default void logInfo(String message, Object... arguments) {
		ManagedLoggerRepository.logInfo(getClass()::getName, message, arguments);
	}

	/**
	 * Logs a message at the warn level.
	 *
	 * @param message the message
	 */
	default void logWarn(String message) {
		ManagedLoggerRepository.logWarn(getClass()::getName, message);
	}

	/**
	 * Logs a message at the warn level, replacing its placeholders with the arguments.
	 *
	 * @param message the message
	 * @param arguments the values of the placeholders
	 */
	default void logWarn(String message, Object... arguments) {
		ManagedLoggerRepository.logWarn(getClass()::getName, message, arguments);
	}

	/**
	 * Logs a message and an exception at the error level, replacing the placeholders of the message with the arguments.
	 *
	 * @param message the message
	 * @param exc the exception
	 * @param arguments the values of the placeholders
	 */
	default void logError(String message, Throwable exc, Object... arguments) {
		ManagedLoggerRepository.logError(getClass()::getName, message, exc, arguments);
	}

	/**
	 * Logs a message at the error level, replacing its placeholders with the arguments.
	 *
	 * @param message the message
	 * @param arguments the values of the placeholders
	 */
	default void logError(String message, Object... arguments) {
		ManagedLoggerRepository.logError(getClass()::getName, message, arguments);
	}

	/**
	 * Logs a message and an exception at the error level.
	 *
	 * @param message the message
	 * @param exc the exception
	 */
	default void logError(String message, Throwable exc) {
		ManagedLoggerRepository.logError(getClass()::getName, message, exc);
	}

	/**
	 * Logs a message at the error level.
	 *
	 * @param message the message
	 */
	default void logError(String message) {
		ManagedLoggerRepository.logError(() -> this.getClass().getName(), message);
	}

	/**
	 * Logs an exception at the error level, with the message {@code Exception occurred}.
	 *
	 * @param exc the exception
	 */
	default void logError(Throwable exc) {
		ManagedLoggerRepository.logError(() -> this.getClass().getName(), exc);
	}


	/**
	 * A repository of loggers, each with a name, usually the name of a class, and with its own enabled levels, all of
	 * them by default. The messages can contain {@code {}} placeholders, which are replaced by the arguments, and they
	 * are preceded by the name of the file and the line of the caller.
	 * <p>
	 * The repository of the library is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#ManagedLoggerRepository}: it writes to SLF4J,
	 * through a {@link SLF4JManagedLoggerRepository}, if SLF4J is in the class path, otherwise to the standard output
	 * and error streams, through a {@link SimpleManagedLoggerRepository}.
	 */
	public static interface Repository extends Closeable {
		/**
		 * The configuration of the repository of the loggers.
		 */
		public static abstract class Configuration {

			/**
			 * The keys of the configuration properties of the repository of the loggers.
			 */
			public static abstract class Key {

				/**
				 * The key of the property that sets the repository: {@code autodetect}, the default value, selects
				 * SLF4J if it is in the class path, otherwise the standard output and error streams, while another
				 * value is the name of a class that implements {@link Repository} and has a constructor that receives
				 * the configuration properties as a {@link Map}.
				 */
				public static final String TYPE = "managed-logger.repository";
				/**
				 * The key of the property that enables the logging, by default {@code true}.
				 */
				public static final String ENABLED_FLAG = "managed-logger.repository.enabled";

				private static final String LOGGING_LEVEL_FLAG_PREFIX = "managed-logger.repository.logging";
				private static final String LOGGING_LEVEL_DISABLED_FLAG_SUFFIX = "disabled-for";

				/**
				 * The key of the property that lists, separated by semicolons, the names of the loggers for which all
				 * the levels are disabled.
				 */
				public static final String ALL_LOGGING_LEVEL_DISABLED_FOR = LOGGING_LEVEL_FLAG_PREFIX + ".all-levels." + LOGGING_LEVEL_DISABLED_FLAG_SUFFIX;
				/**
				 * The key of the property that lists, separated by semicolons, the names of the loggers for which the
				 * trace level is disabled.
				 */
				public static final String TRACE_LOGGING_DISABLED_FOR = LOGGING_LEVEL_FLAG_PREFIX + ".trace." + LOGGING_LEVEL_DISABLED_FLAG_SUFFIX;
				/**
				 * The key of the property that lists, separated by semicolons, the names of the loggers for which the
				 * debug level is disabled.
				 */
				public static final String DEBUG_LOGGING_DISABLED_FOR = LOGGING_LEVEL_FLAG_PREFIX + ".debug." + LOGGING_LEVEL_DISABLED_FLAG_SUFFIX;
				/**
				 * The key of the property that lists, separated by semicolons, the names of the loggers for which the
				 * info level is disabled.
				 */
				public static final String INFO_LOGGING_DISABLED_FOR = LOGGING_LEVEL_FLAG_PREFIX + ".info." + LOGGING_LEVEL_DISABLED_FLAG_SUFFIX;
				/**
				 * The key of the property that lists, separated by semicolons, the names of the loggers for which the
				 * warn level is disabled: by default the class loaders of the library.
				 */
				public static final String WARN_LOGGING_DISABLED_FOR = LOGGING_LEVEL_FLAG_PREFIX + ".warn." + LOGGING_LEVEL_DISABLED_FLAG_SUFFIX;
				/**
				 * The key of the property that lists, separated by semicolons, the names of the loggers for which the
				 * error level is disabled.
				 */
				public static final String ERROR_LOGGING_DISABLED_FOR = LOGGING_LEVEL_FLAG_PREFIX + ".error." + LOGGING_LEVEL_DISABLED_FLAG_SUFFIX;
			}

			/**
			 * The default values of the configuration properties of the repository of the loggers.
			 */
			public final static Map<String, Object> DEFAULT_VALUES;

			static {
				Map<String, Object> defaultValues = new HashMap<>();

				defaultValues.put(Key.TYPE, "autodetect");
				defaultValues.put(Key.ENABLED_FLAG, String.valueOf(true));

				String defaultValuesSeparator = (String)org.burningwave.core.iterable.IterableObjectHelper.Configuration.DEFAULT_VALUES.get(
					org.burningwave.core.iterable.IterableObjectHelper.Configuration.Key.DEFAULT_VALUES_SEPERATOR
				);

				//The semicolons in this value value will be replaced by the method StaticComponentContainer.adjustConfigurationValues
				defaultValues.put(Key.WARN_LOGGING_DISABLED_FOR,
					ComponentContainer.class.getName() + "$ClassLoader" + defaultValuesSeparator +
					MemoryClassLoader.class.getName() + defaultValuesSeparator +
					PathScannerClassLoader.class.getName() + defaultValuesSeparator
				);

				DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
			}
		}

		/**
		 * Creates the repository set by the {@link Configuration.Key#TYPE} property: if it cannot be created, it throws
		 * an {@link Exception}, even though it does not declare it.
		 *
		 * @param config the configuration properties
		 * @return the new repository
		 */
		public static ManagedLogger.Repository create(
			Map<?, ?> config
		) {
			try {
				String className = IterableObjectHelper.resolveStringValue(
					ResolveConfig.forNamedKey(org.burningwave.core.ManagedLogger.Repository.Configuration.Key.TYPE)
					.on(config)
					.withDefaultValues(ManagedLogger.Repository.Configuration.DEFAULT_VALUES)
				);
				if ("autodetect".equalsIgnoreCase(className = className.trim())) {
					try {
						Driver.getClassByName("org.slf4j.Logger", false,
							ManagedLogger.Repository.class.getClassLoader(),
							ManagedLogger.Repository.class
						);
						return new org.burningwave.core.SLF4JManagedLoggerRepository(config);
					} catch (Throwable exc2) {
						return new org.burningwave.core.SimpleManagedLoggerRepository(config);
					}
				} else {
					return (org.burningwave.core.ManagedLogger.Repository)
						Driver.getClassByName(className, false,
							ManagedLogger.Repository.class.getClassLoader(),
							ManagedLogger.Repository.class
						).getConstructor(Map.class).newInstance(config);
				}

			} catch (Throwable exc) {
				exc.printStackTrace();
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		}

		/**
		 * Sets the levels enabled for some loggers, replacing the current ones.
		 *
		 * @param logLevel the levels to enable
		 * @param classNames the names of the loggers
		 */
		public void setLoggingLevelFor(LoggingLevel logLevel, String... classNames);

		/**
		 * Sets the flags of the levels enabled for the logger of a class, replacing the current ones.
		 *
		 * @param cls the class
		 * @param flag the flags, combined from the constants of {@link LoggingLevel}
		 */
		public void setLoggingLevelFlags(Class<?> cls, Integer flag);

		/**
		 * Returns the flags of the levels enabled for the logger of a class.
		 *
		 * @param cls the class
		 * @return the flags, combined from the constants of {@link LoggingLevel}
		 */
		public Integer getLoggingLevelFlags(Class<?> cls);

		/**
		 * Enables some levels for some loggers, keeping the other enabled levels.
		 *
		 * @param logLevel the levels to enable
		 * @param classNames the names of the loggers
		 */
		public void addLoggingLevelFor(LoggingLevel logLevel, String... classNames);

		/**
		 * Disables some levels for some loggers.
		 *
		 * @param logLevel the levels to disable
		 * @param classNames the names of the loggers
		 */
		public void removeLoggingLevelFor(LoggingLevel logLevel, String... classNames);

		/**
		 * Tells whether the logging is enabled.
		 *
		 * @return {@code true} if the logging is enabled
		 */
		public boolean isEnabled();

		/**
		 * Disables the logging of all the loggers.
		 */
		public void disableLogging();

		/**
		 * Enables the logging, with the levels enabled for each logger.
		 */
		public void enableLogging();

		/**
		 * Disables all the levels of a logger.
		 *
		 * @param clientName the name of the logger
		 */
		public void disableLogging(String clientName);

		/**
		 * Enables all the levels of a logger.
		 *
		 * @param clientName the name of the logger
		 */
		public void enableLogging(String clientName);

		/**
		 * Logs a message at the error level, replacing its placeholders with the arguments.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 * @param arguments the values of the placeholders
		 */
		public void logError(Supplier<String> clientNameSupplier, String message, Object... arguments);

		/**
		 * Logs a message and an exception at the error level, replacing the placeholders of the message with the
		 * arguments.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 * @param exc the exception
		 * @param arguments the values of the placeholders
		 */
		public void logError(Supplier<String> clientNameSupplier, String message, Throwable exc, Object... arguments);

		/**
		 * Logs a message and an exception at the error level.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 * @param exc the exception
		 */
		public void logError(Supplier<String> clientNameSupplier, String message, Throwable exc);

		/**
		 * Logs a message at the error level.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 */
		public void logError(Supplier<String> clientNameSupplier, String message);

		/**
		 * Logs an exception at the error level, with the message {@code Exception occurred}.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param exc the exception
		 */
		public void logError(Supplier<String> clientNameSupplier, Throwable exc);

		/**
		 * Logs a message at the debug level.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 */
		public void logDebug(Supplier<String> clientNameSupplier, String message);

		/**
		 * Logs a message at the debug level, replacing its placeholders with the arguments.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 * @param arguments the values of the placeholders
		 */
		public void logDebug(Supplier<String> clientNameSupplier, String message, Object... arguments);

		/**
		 * Logs a message at the info level.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 */
		public void logInfo(Supplier<String> clientNameSupplier, String message);

		/**
		 * Logs a message at the info level, replacing its placeholders with the arguments.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 * @param arguments the values of the placeholders
		 */
		public void logInfo(Supplier<String> clientNameSupplier, String message, Object... arguments);

		/**
		 * Logs a message at the warn level.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 */
		public void logWarn(Supplier<String> clientNameSupplier, String message);

		/**
		 * Logs a message at the warn level, replacing its placeholders with the arguments.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 * @param arguments the values of the placeholders
		 */
		public void logWarn(Supplier<String> clientNameSupplier, String message, Object... arguments);

		/**
		 * Logs a message at the trace level.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 */
		public void logTrace(Supplier<String> clientNameSupplier, String message);

		/**
		 * Logs a message at the trace level, replacing its placeholders with the arguments.
		 *
		 * @param clientNameSupplier the supplier of the name of the logger, usually the name of a class
		 * @param message the message
		 * @param arguments the values of the placeholders
		 */
		public void logTrace(Supplier<String> clientNameSupplier, String message, Object... arguments);

		/**
		 * The base class of the repositories: it enables the logging and disables the levels of the loggers as the
		 * configuration properties set, and it listens to their changes.
		 */
		public static abstract class Abst implements Repository, org.burningwave.core.iterable.Properties.Listener  {
			boolean isEnabled;
			String instanceId;
			Map<?, ?> config;
			Abst(Map<?, ?> config) {
				this.config = config;
				instanceId = this.toString();
				initSpecificElements(config);
				if (getEnabledLoggingFlag(config)) {
					enableLogging();
				}
				removeLoggingLevels(config);
				checkAndListenTo(config);
			}

			abstract void initSpecificElements(Map<?, ?> properties);

			abstract void resetSpecificElements();

			boolean getEnabledLoggingFlag(Map<?, ?> properties) {
				return Objects.toBoolean(
					IterableObjectHelper.resolveStringValue(
						ResolveConfig.forNamedKey(Configuration.Key.ENABLED_FLAG)
						.on(properties)
					)
				);
			}

			/**
			 * Enables the logging, or applies again the levels disabled by the configuration, when the related
			 * properties change.
			 *
			 * @param <K> the type of the keys of the properties
			 * @param <V> the type of the values of the properties
			 * @param properties the properties that changed
			 * @param event the kind of change
			 * @param key the key of the property that changed
			 * @param newValue the new value of the property
			 * @param oldValue the previous value of the property
			 */
			@Override
			public <K, V> void processChangeNotification(org.burningwave.core.iterable.Properties properties, Event event,
					K key, V newValue, V oldValue) {
				if (key instanceof String) {
					String keyAsString = (String)key;
					if (keyAsString.equals(Configuration.Key.ENABLED_FLAG)) {
						if (getEnabledLoggingFlag(properties)) {
							enableLogging();
						}
					}
					if (keyAsString.startsWith(Configuration.Key.LOGGING_LEVEL_FLAG_PREFIX)) {
						resetSpecificElements();
						removeLoggingLevels(properties);
					}
				}
			}

			void removeLoggingLevels(Map<?, ?> properties) {
				removeLoggingLevels(properties, Repository.Configuration.Key.TRACE_LOGGING_DISABLED_FOR, LoggingLevel.TRACE);
				removeLoggingLevels(properties, Repository.Configuration.Key.DEBUG_LOGGING_DISABLED_FOR, LoggingLevel.DEBUG);
				removeLoggingLevels(properties, Repository.Configuration.Key.INFO_LOGGING_DISABLED_FOR, LoggingLevel.INFO);
				removeLoggingLevels(properties, Repository.Configuration.Key.WARN_LOGGING_DISABLED_FOR, LoggingLevel.WARN);
				removeLoggingLevels(properties, Repository.Configuration.Key.ERROR_LOGGING_DISABLED_FOR, LoggingLevel.ERROR);
				removeLoggingLevels(properties, Repository.Configuration.Key.ALL_LOGGING_LEVEL_DISABLED_FOR,
					LoggingLevel.TRACE, LoggingLevel.DEBUG, LoggingLevel.INFO, LoggingLevel.WARN, LoggingLevel.ERROR
				);
			}

			/**
			 * Disables some levels for the loggers listed, separated by semicolons, in a configuration property.
			 *
			 * @param properties the configuration properties
			 * @param configKey the key of the property that lists the loggers
			 * @param loggingLevels the levels to disable
			 */
			protected void removeLoggingLevels(Map<?, ?> properties, String configKey, LoggingLevel... loggingLevels) {
				String loggerDisabledFor = (String)properties.get(configKey);
				if (loggerDisabledFor != null) {
					for (LoggingLevel loggingLevel : loggingLevels) {
						removeLoggingLevelFor(loggingLevel, loggerDisabledFor.split(IterableObjectHelper.getDefaultValuesSeparator()));
					}
				}
			}

			/**
			 * Enables some levels for the loggers listed, separated by semicolons, in a configuration property.
			 *
			 * @param properties the configuration properties
			 * @param configKey the key of the property that lists the loggers
			 * @param loggingLevels the levels to enable
			 */
			protected void addLoggingLevels(Properties properties, String configKey, LoggingLevel... loggingLevels) {
				String loggerEnabledFor = properties.getProperty(configKey);
				if (loggerEnabledFor != null) {
					for (LoggingLevel loggingLevel : loggingLevels) {
						addLoggingLevelFor(loggingLevel, loggerEnabledFor.split(IterableObjectHelper.getDefaultValuesSeparator()));
					}
				}
			}

			@Override
			public boolean isEnabled() {
				return isEnabled;
			}

			@Override
			public void disableLogging() {
				isEnabled = false;
			}

			@Override
			public void enableLogging() {
				isEnabled = true;
			}

			String addDetailsToMessage(String message, StackTraceElement stackTraceElement) {
				return "(" + stackTraceElement.getFileName() + ":" + stackTraceElement.getLineNumber() + ") - " + message;
			}

			@Override
			public void close() {
				checkAndUnregister(config);
				config = null;
				instanceId = null;
			}
		}
	}
}
