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

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import org.burningwave.core.Executable;
import org.burningwave.core.assembler.ComponentSupplier;
import org.burningwave.core.concurrent.QueuedTaskExecutor;
import org.burningwave.core.io.FileSystemItem;
import org.burningwave.core.io.PathHelper;


/**
 * Executes source code: the code becomes the body of the method of a class that implements {@link Executable}, which
 * the {@link ClassFactory} compiles and loads, and which is then executed. The code can be supplied through a
 * {@link BodySourceGenerator} or contained in a property of a configuration:
 * <pre>{@code
 * CodeExecutor codeExecutor = componentSupplier.getCodeExecutor();
 * Integer sum = codeExecutor.execute(
 *     BodySourceGenerator.createSimple().addCodeLine("return 1 + 2;")
 * );
 * //The value of the property is executed as code
 * Object result = codeExecutor.executeProperty("custom-code", "parameter value");
 * }</pre>
 * The code receives its parameters in the {@code parameter} array; the exceptions that it throws are rethrown as they
 * are, even the checked ones. The code executor is supplied by
 * {@link org.burningwave.core.assembler.ComponentSupplier#getCodeExecutor()}.
 */
public interface CodeExecutor {

	/**
	 * The configuration of the code executor.
	 */
	public static abstract class Configuration {

		/**
		 * The keys of the configuration properties of the code executor, and the suffixes of the keys of the properties
		 * that complete a property that contains code.
		 */
		public static abstract class Key {
			/**
			 * The key of the property that contains the imports common to the code of the configuration properties of
			 * the library: the default imports of those properties include it.
			 */
			public static final String COMMON_IMPORTS = "code-executor.common.imports";
			/**
			 * The key of the property that contains imports added to the {@link #COMMON_IMPORTS} property, empty by
			 * default.
			 */
			public static final String ADDITIONAL_COMMON_IMPORTS = "code-executor.common.additional-imports";
			/**
			 * The suffix of the key of the property that contains the imports of the code of another property.
			 */
			public static final String PROPERTIES_FILE_IMPORTS_SUFFIX = ".imports";
			/**
			 * The name of the element that some keys of the properties of a supplier contain, such as
			 * {@code .supplier.imports}.
			 */
			public static final String PROPERTIES_FILE_SUPPLIER_KEY = "supplier";
			/**
			 * The name of the element that some keys of the properties of an executor contain, such as
			 * {@code .executor.imports}.
			 */
			public static final String PROPERTIES_FILE_EXECUTOR_KEY = "executor";
			/**
			 * The suffix of the key of the property that contains the imports of the code of a supplier,
			 * {@code .supplier.imports}.
			 */
			public static final String PROPERTIES_FILE_SUPPLIER_IMPORTS_SUFFIX = "." + PROPERTIES_FILE_SUPPLIER_KEY + PROPERTIES_FILE_IMPORTS_SUFFIX;
			/**
			 * The suffix of the key of the property that contains the imports of the code of an executor,
			 * {@code .executor.imports}.
			 */
			public static final String PROPERTIES_FILE_EXECUTOR_IMPORTS_SUFFIX = "." + PROPERTIES_FILE_EXECUTOR_KEY + PROPERTIES_FILE_IMPORTS_SUFFIX;
			/**
			 * The suffix of the key of the property that contains the name of the class generated for the code of
			 * another property.
			 */
			public static final String PROPERTIES_FILE_CLASS_NAME_SUFFIX = ".name";
			/**
			 * The suffix of the key of the property that contains the name of the class generated for the code of a
			 * supplier, {@code .supplier.name}.
			 */
			public static final String PROPERTIES_FILE_SUPPLIER_NAME_SUFFIX = "." + PROPERTIES_FILE_SUPPLIER_KEY + PROPERTIES_FILE_CLASS_NAME_SUFFIX;
			/**
			 * The suffix of the key of the property that contains the name of the class generated for the code of an
			 * executor, {@code .executor.name}.
			 */
			public static final String PROPERTIES_FILE_EXECUTOR_NAME_SUFFIX = "." + PROPERTIES_FILE_EXECUTOR_KEY + PROPERTIES_FILE_CLASS_NAME_SUFFIX;
			/**
			 * The suffix of the key of the property that contains the simple name of the class generated for the code
			 * of another property.
			 */
			public static final String PROPERTIES_FILE_CLASS_SIMPLE_NAME_SUFFIX = ".simple-name";
			/**
			 * The suffix of the key of the property that contains the simple name of the class generated for the code
			 * of a supplier, {@code .supplier.simple-name}.
			 */
			public static final String PROPERTIES_FILE_SUPPLIER_SIMPLE_NAME_SUFFIX = "." + PROPERTIES_FILE_SUPPLIER_KEY + PROPERTIES_FILE_CLASS_SIMPLE_NAME_SUFFIX;
			/**
			 * The suffix of the key of the property that contains the simple name of the class generated for the code
			 * of an executor, {@code .executor.simple-name}.
			 */
			public static final String PROPERTIES_FILE_EXECUTOR_SIMPLE_NAME_SUFFIX = "." + PROPERTIES_FILE_EXECUTOR_KEY + PROPERTIES_FILE_CLASS_SIMPLE_NAME_SUFFIX;

		}

		/**
		 * The default values of the configuration properties of the code executor.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(Key.COMMON_IMPORTS,
				"static " + org.burningwave.core.assembler.StaticComponentContainer.class.getName() + ".BackgroundExecutor" + IterableObjectHelper.getDefaultValuesSeparator() +
				"static " + org.burningwave.core.assembler.StaticComponentContainer.class.getName() + ".ManagedLoggerRepository" + IterableObjectHelper.getDefaultValuesSeparator() +
				"${"+ Key.ADDITIONAL_COMMON_IMPORTS +  "}" + IterableObjectHelper.getDefaultValuesSeparator() +
 				ComponentSupplier.class.getName() + IterableObjectHelper.getDefaultValuesSeparator() +
				Function.class.getName() + IterableObjectHelper.getDefaultValuesSeparator() +
				FileSystemItem.class.getName() + IterableObjectHelper.getDefaultValuesSeparator() +
				PathHelper.class.getName() + IterableObjectHelper.getDefaultValuesSeparator() +
				QueuedTaskExecutor.ProducerTask.class.getName() + IterableObjectHelper.getDefaultValuesSeparator() +
				QueuedTaskExecutor.Task.class.getName() + IterableObjectHelper.getDefaultValuesSeparator() +
				Supplier.class.getName() + IterableObjectHelper.getDefaultValuesSeparator()
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}

	}

	/**
	 * Creates a code executor. Usually it is not called directly: the code executor is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getCodeExecutor()}.
	 *
	 * @param classFactorySupplier the supplier of the class factory that compiles and loads the code
	 * @param pathHelper the path helper used to find the properties files
	 * @param config the configuration of the code executor, which also contains the properties that the code can be
	 * read from
	 * @return the new code executor
	 */
	public static CodeExecutor create(
		Supplier<ClassFactory> classFactorySupplier,
		PathHelper pathHelper,
		Map<?, ?> config
	) {
		return new CodeExecutorImpl(
			classFactorySupplier,
			pathHelper,
			config
		);
	}

	/**
	 * Executes the code contained in a property of the configuration of this code executor, that is of its component
	 * container: see {@link ExecuteConfig.ForProperties}.
	 *
	 * @param <T> the type of the result
	 * @param propertyName the name of the property
	 * @param params the parameters, which the code receives in the {@code parameter} array
	 * @return the result of the code
	 */
	public <T> T executeProperty(String propertyName, Object... params);

	/**
	 * Executes the code contained in a property, read from the properties, from the properties file or from the
	 * configuration of this code executor, as the configuration sets.
	 *
	 * @param <E> the type of the configuration
	 * @param <T> the type of the result
	 * @param config the configuration of the execution
	 * @return the result of the code
	 */
	public <E extends ExecuteConfig<E>, T> T execute(ExecuteConfig.ForProperties config);

	/**
	 * Executes the code supplied by a body source generator.
	 *
	 * @param <E> the type of the configuration
	 * @param <T> the type of the result
	 * @param body the body source generator
	 * @return the result of the code
	 */
	public <E extends ExecuteConfig<E>, T> T execute(BodySourceGenerator body);

	/**
	 * Executes the code of a configuration: the executor class is compiled, or loaded if the class loader already has
	 * it, then instantiated and executed with the parameters of the configuration.
	 *
	 * @param <E> the type of the configuration
	 * @param <T> the type of the result
	 * @param config the configuration of the execution
	 * @return the result of the code
	 */
	public <E extends ExecuteConfig<E>, T> T execute(E config);

	/**
	 * Compiles, or loads if the class loader already has it, the executor class of a configuration, without executing
	 * it.
	 *
	 * @param <E> the type of the configuration
	 * @param <T> the type of the executor
	 * @param config the configuration of the execution
	 * @return the executor class
	 */
	public <E extends LoadOrBuildAndDefineConfig.ForCodeExecutorAbst<E>, T extends Executable> Class<T> loadOrBuildAndDefineExecutorSubType(
			E config);
}
