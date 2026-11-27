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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import org.burningwave.core.Executable;

/**
 * The configuration of an execution of the {@link CodeExecutor}: the code becomes the body of the method of a class
 * that implements {@link Executable}, which is compiled, loaded and executed. The code receives its parameters in the
 * {@code parameter} array and its return value is the result of the execution.
 * <p>
 * {@link ForBodySourceGenerator} supplies the code through a {@link BodySourceGenerator}, {@link ForProperties} reads
 * it from a property:
 * <pre>{@code
 * Integer sum = componentSupplier.getCodeExecutor().execute(
 *     ExecuteConfig.forBodySourceGenerator()
 *     .addCodeLine("return (Integer)parameter[0] + (Integer)parameter[1];")
 *     .withParameter(1, 2)
 * );
 * }</pre>
 * By default the executor class is defined in a new {@link MemoryClassLoader} whose parent is the default class loader
 * of the class factory.
 *
 * @param <C> the type of the configuration
 */
@SuppressWarnings("unchecked")
public abstract class ExecuteConfig<C extends ExecuteConfig<C>> extends LoadOrBuildAndDefineConfig.ForCodeExecutorAbst<C> {
	ClassLoader parentClassLoader;
	boolean useDefaultClassLoaderAsParentIfParentClassLoaderIsNull;
	List<Object> params;
	boolean useDefaultClassLoaderAsParentIfParentClassLoaderIsNullHasBeenCalled;

	ExecuteConfig(String name, BodySourceGenerator bodySG) {
		super(name, bodySG);
		this.useDefaultClassLoaderAsParentIfParentClassLoaderIsNull = true;
	}

	/**
	 * Sets the parent of the class loader where the executor class is defined, instead of the default class loader of
	 * the class factory. If the configuration also sets a class loader through {@link #useClassLoader(ClassLoader)},
	 * its parent is replaced during the execution.
	 *
	 * @param parentClassLoader the parent class loader
	 * @return this configuration
	 */
	public C useAsParentClassLoader(ClassLoader parentClassLoader) {
		this.parentClassLoader = parentClassLoader;
		return (C)this;
	}

	/**
	 * Sets whether the default class loader of the class factory becomes the parent of the class loader of the executor
	 * class when no parent has been set through {@link #useAsParentClassLoader(ClassLoader)}. It is {@code true} by
	 * default, unless a class loader has been set through {@link #useClassLoader(ClassLoader)}.
	 *
	 * @param flag {@code true} to use the default class loader of the class factory as parent
	 * @return this configuration
	 */
	public C useDefaultClassLoaderAsParent(boolean flag) {
		this.useDefaultClassLoaderAsParentIfParentClassLoaderIsNull = flag;
		useDefaultClassLoaderAsParentIfParentClassLoaderIsNullHasBeenCalled = true;
		return (C)this;
	}

	/**
	 * Adds parameters, which the code receives in the {@code parameter} array: calling it with {@code null} adds a
	 * {@code null} element.
	 *
	 * @param parameters the parameters
	 * @return this configuration
	 */
	public C withParameter(Object... parameters) {
		if (params == null) {
			params = new ArrayList<>();
		}
		if (parameters != null) {
			for (Object param : parameters) {
				params.add(param);
			}
		} else {
			params.add(null);
		}
		return (C)this;
	}

	ClassLoader getParentClassLoader() {
		return parentClassLoader;
	}

	boolean isUseDefaultClassLoaderAsParentIfParentClassLoaderIsNull() {
		return useDefaultClassLoaderAsParentIfParentClassLoaderIsNull;
	}

	/**
	 * Sets the class loader where the executor class is defined, instead of a new one: unless
	 * {@link #useDefaultClassLoaderAsParent(boolean)} has been called, the default class loader of the class factory no
	 * longer becomes its parent.
	 *
	 * @param classLoader the class loader
	 * @return this configuration
	 */
	@Override
	public C useClassLoader(ClassLoader classLoader) {
		if (!useDefaultClassLoaderAsParentIfParentClassLoaderIsNullHasBeenCalled) {
			useDefaultClassLoaderAsParentIfParentClassLoaderIsNull = false;
		}
		return super.useClassLoader(classLoader);
	}

	Object[] getParams() {
		return params != null ?
			params.toArray(new Object[params.size()]) :
			null;
	}

	/**
	 * Creates a configuration that reads the code from the configuration of the code executor, that is of its component
	 * container: set the name of the property through {@link ForProperties#setPropertyName(String)}.
	 *
	 * @return the new configuration
	 */
	public static ExecuteConfig.ForProperties fromDefaultProperties() {
		return new ForProperties();
	}

	/**
	 * Creates a configuration that reads the code from a {@link Properties} object: set the name of the property
	 * through {@link ForProperties#setPropertyName(String)}.
	 *
	 * @param properties the properties that contain the code
	 * @return the new configuration
	 */
	public static ExecuteConfig.ForProperties forProperties(Properties properties) {
		ExecuteConfig.ForProperties fromProperties = new ForProperties();
		fromProperties.properties = properties;
		return fromProperties;
	}

	/**
	 * Creates a configuration that reads the code from a property of the configuration of the code executor, that is of
	 * its component container.
	 *
	 * @param propertyName the name of the property that contains the code
	 * @return the new configuration
	 */
	public static ExecuteConfig.ForProperties forProperty(String propertyName) {
		ExecuteConfig.ForProperties fromProperties = new ForProperties();
		fromProperties.propertyName = propertyName;
		return fromProperties;
	}

	/**
	 * Creates a configuration that reads the code from a properties file: set the name of the property through
	 * {@link ForProperties#setPropertyName(String)}. The path is relative to the class paths unless
	 * {@link ForProperties#setFilePathAsAbsolute(boolean)} makes it absolute.
	 *
	 * @param filePath the path of the properties file
	 * @return the new configuration
	 */
	public static ExecuteConfig.ForProperties forPropertiesFile(String filePath) {
		ExecuteConfig.ForProperties fromProperties = new ForProperties();
		fromProperties.filePath = filePath;
		return fromProperties;
	}

	/**
	 * Creates a configuration whose code is added through the methods of {@link ForBodySourceGenerator}.
	 *
	 * @return the new configuration
	 */
	public static ExecuteConfig.ForBodySourceGenerator forBodySourceGenerator() {
		return forBodySourceGenerator(BodySourceGenerator.createSimple());
	}

	/**
	 * Creates a configuration whose code is supplied by a body source generator.
	 *
	 * @param body the body source generator
	 * @return the new configuration
	 */
	public static ExecuteConfig.ForBodySourceGenerator forBodySourceGenerator(BodySourceGenerator body) {
		return new ForBodySourceGenerator(body);
	}


	/**
	 * The configuration of an execution whose code is the value of a property. The value can be a single expression,
	 * which becomes the return value, or a sequence of statements separated by semicolons, which returns {@code null}
	 * if it has no {@code return}; the placeholders in it are resolved. The other properties with the same name and a
	 * suffix complete the configuration:
	 * <ul>
	 * <li>{@code .imports}, or {@code .supplier.imports} or {@code .executor.imports}: the types imported by the code,
	 * separated by semicolons;</li>
	 * <li>{@code .name}, or {@code .supplier.name} or {@code .executor.name}: the name of the executor class;</li>
	 * <li>{@code .simple-name}, or {@code .supplier.simple-name} or {@code .executor.simple-name}: the simple name of
	 * the executor class.</li>
	 * </ul>
	 */
	public static class ForProperties extends ExecuteConfig<ExecuteConfig.ForProperties> {
		private Map<?, ?> properties;
		private String propertyName;
		private String filePath;
		private boolean isAbsoluteFilePath;
		private boolean indentCodeActive;
		private Map<?, ?> defaultValues;

		private ForProperties() {
			super(
				Executable.class.getPackage().getName() + ".CodeExecutor_" + UUID.randomUUID().toString().replaceAll("-", ""),
				BodySourceGenerator.createSimple()
			);
			isAbsoluteFilePath = false;
			indentCodeActive = true;
			virtualizeClasses(false);
		}


		/**
		 * Sets the name of the property that contains the code.
		 *
		 * @param propertyName the name of the property
		 * @return this configuration
		 */
		public ExecuteConfig.ForProperties setPropertyName(String propertyName) {
			this.propertyName = propertyName;
			return this;
		}

		/**
		 * Sets whether the path of the properties file is absolute, instead of relative to the class paths.
		 *
		 * @param flag {@code true} if the path is absolute
		 * @return this configuration
		 */
		public ExecuteConfig.ForProperties setFilePathAsAbsolute(boolean flag) {
			this.isAbsoluteFilePath = flag;
			return this;
		}

		/**
		 * Adds a default value, used for a property, or for a placeholder, that is not in the properties.
		 *
		 * @param key the key of the property
		 * @param value the default value
		 * @return this configuration
		 */
		public ExecuteConfig.ForProperties withDefaultPropertyValue(String key, String value) {
			if (defaultValues == null) {
				defaultValues = new HashMap<>();
			}
			((Map<Object, Object>)defaultValues).put(key, value);
			return this;
		}

		/**
		 * Adds default values, used for the properties, or for the placeholders, that are not in the properties.
		 *
		 * @param defaultValues the default values
		 * @return this configuration
		 */
		public ExecuteConfig.ForProperties withDefaultPropertyValues(Map<?, ?> defaultValues) {
			if (this.defaultValues == null && defaultValues != null) {
				this.defaultValues = new HashMap<>();
			}
			((Map<Object, Object>)this.defaultValues).putAll(defaultValues);
			return this;
		}

		Map<?, ?> getProperties() {
			return properties;
		}


		String getPropertyName() {
			return propertyName;
		}


		String getFilePath() {
			return filePath;
		}


		boolean isAbsoluteFilePath() {
			return isAbsoluteFilePath;
		}


		Map<?, ?> getDefaultValues() {
			return defaultValues;
		}

		/**
		 * Sets whether the statements of the code are split into lines, one per statement: it is {@code true} by
		 * default.
		 *
		 * @param flag {@code true} to put each statement on its own line
		 * @return this configuration
		 */
		public ExecuteConfig.ForProperties indentCodeActive(boolean flag) {
			this.indentCodeActive = flag;
			return this;
		}

		boolean isIndentCodeActive() {
			return indentCodeActive;
		}

	}


	/**
	 * The configuration of an execution whose code is supplied through a {@link BodySourceGenerator}.
	 */
	public static class ForBodySourceGenerator extends ExecuteConfig<ExecuteConfig.ForBodySourceGenerator> {

		private ForBodySourceGenerator(BodySourceGenerator body) {
			super(
				Executable.class.getPackage().getName() + ".CodeExecutor_" + UUID.randomUUID().toString().replaceAll("-", ""),
				body
			);
			virtualizeClasses(false);
		}

		/**
		 * Adds lines of code.
		 *
		 * @param lineOfCode the lines of code
		 * @return this configuration
		 */
		public ExecuteConfig.ForBodySourceGenerator addCodeLine(String... lineOfCode) {
			body.addCodeLine(lineOfCode);
			return this;
		}

		/**
		 * Adds code on the current line, without starting a new one.
		 *
		 * @param code the code
		 * @return this configuration
		 */
		public ExecuteConfig.ForBodySourceGenerator addCode(String... code) {
			body.addCode(code);
			return this;
		}

		/**
		 * Adds the code made by source generators.
		 *
		 * @param generators the source generators
		 * @return this configuration
		 */
		public ExecuteConfig.ForBodySourceGenerator addCode(SourceGenerator... generators) {
			body.addElement(generators);
			return this;
		}

		/**
		 * Imports types in the code.
		 *
		 * @param classes the types to import
		 * @return this configuration
		 */
		public ExecuteConfig.ForBodySourceGenerator useType(Class<?>... classes) {
			body.useType(classes);
			return this;
		}
	}
}