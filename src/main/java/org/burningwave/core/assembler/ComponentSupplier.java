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

import java.util.function.Supplier;

import org.burningwave.core.Cleanable;
import org.burningwave.core.Closeable;
import org.burningwave.core.Component;
import org.burningwave.core.classes.ByteCodeHunter;
import org.burningwave.core.classes.ClassFactory;
import org.burningwave.core.classes.ClassHunter;
import org.burningwave.core.classes.ClassPathHelper;
import org.burningwave.core.classes.ClassPathHunter;
import org.burningwave.core.classes.CodeExecutor;
import org.burningwave.core.classes.FunctionalInterfaceFactory;
import org.burningwave.core.classes.JavaMemoryCompiler;
import org.burningwave.core.classes.PathScannerClassLoader;
import org.burningwave.core.io.PathHelper;

/**
 * Supplies the dynamic components of the library, such as the hunters, the {@link ClassFactory} and the
 * {@link CodeExecutor}: each component is created the first time that it is requested and then reused.
 * <p>
 * {@link ComponentContainer} is the implementation of this interface: {@link #getInstance()} returns its singleton
 * instance, configured through the {@code burningwave.properties} files, while
 * {@link ComponentContainer#create(String)} and {@link ComponentContainer#create(java.util.Map)} create other instances
 * with their own configuration. For example:
 * <pre>{@code
 * ComponentSupplier componentSupplier = ComponentSupplier.getInstance();
 * ClassHunter classHunter = componentSupplier.getClassHunter();
 * }</pre>
 */
public interface ComponentSupplier extends Cleanable, Closeable {

	/**
	 * Returns the singleton component container, which is created the first time that this method is called and is
	 * configured through the {@code burningwave.properties} files found in the class paths: see
	 * {@link ComponentContainer#getInstance()}.
	 *
	 * @return the singleton component container
	 */
	public static ComponentSupplier getInstance() {
		return ComponentContainer.getInstance();
	}

	/**
	 * Resets all the component containers that are not closed: see {@link ComponentContainer#resetAll()}.
	 */
	public static void resetAll() {
		ComponentContainer.resetAll();
	}

	/**
	 * Clears the caches of all the component containers, closing the search results of the hunters and the class
	 * retrievers of the class factories: see {@link ComponentContainer#clearAll()}.
	 */
	public static void clearAll() {
		ComponentContainer.clearAll();
	}

	/**
	 * Clears the caches of all the component containers: see
	 * {@link ComponentContainer#clearAll(boolean, boolean, boolean)}.
	 *
	 * @param closeHuntersResults if {@code true}, closes the search results of the hunters of each container
	 * @param closeClassRetrievers if {@code true}, closes the class retrievers of the class factory of each container
	 * @param clearFileSystemItemReferences if {@code true}, also resets the cached
	 * {@link org.burningwave.core.io.FileSystemItem} objects
	 */
	public static void clearAll(boolean closeHuntersResults, boolean closeClassRetrievers, boolean clearFileSystemItemReferences) {
		ComponentContainer.clearAll(closeHuntersResults, closeClassRetrievers, clearFileSystemItemReferences);
	}

	/**
	 * Clears the caches of this component supplier: depending on the flags, closes the search results of its hunters
	 * and the class retrievers of its class factory, which is reset anyway. It also clears the caches of the global
	 * {@link StaticComponentContainer#Cache Cache} component, except the one of the
	 * {@link org.burningwave.core.io.FileSystemItem} objects.
	 *
	 * @param closeHuntersResults if {@code true}, closes the search results of the hunters of this supplier
	 * @param closeClassRetrievers if {@code true}, closes the class retrievers of the class factory of this supplier
	 * @param clearFileSystemItemReferences if {@code true}, also resets the cached
	 * {@link org.burningwave.core.io.FileSystemItem} objects
	 */
	public void clear(boolean closeHuntersResults, boolean closeClassRetrievers, boolean clearFileSystemItemReferences);

	/**
	 * Returns the component registered under a type, creating and registering it through the supplier if it does not
	 * exist yet: the creation happens only once even if more threads request the component at the same time.
	 *
	 * @param <I> the type under which the component is registered
	 * @param <T> the type of the component returned
	 * @param cls the type under which the component is registered
	 * @param componentSupplier the supplier that creates the component if it does not exist
	 * @return the component registered under the type
	 */
	public<I, T extends Component> T getOrCreate(Class<I> cls, Supplier<I> componentSupplier);

	/**
	 * Returns the {@link ByteCodeHunter} of this supplier, which searches the class paths for classes and returns their
	 * byte code without loading them.
	 *
	 * @return the byte code hunter
	 */
	public ByteCodeHunter getByteCodeHunter();

	/**
	 * Returns the {@link ClassFactory} of this supplier, which compiles source code and loads the generated classes.
	 *
	 * @return the class factory
	 */
	public ClassFactory getClassFactory();

	/**
	 * Returns the {@link CodeExecutor} of this supplier, which executes source code supplied through a
	 * {@link org.burningwave.core.classes.BodySourceGenerator} or contained in a property of a configuration.
	 *
	 * @return the code executor
	 */
	public CodeExecutor getCodeExecutor();

	/**
	 * Returns the {@link ClassHunter} of this supplier, which searches the class paths for classes and loads them.
	 *
	 * @return the class hunter
	 */
	public ClassHunter getClassHunter();

	/**
	 * Returns the {@link ClassPathHunter} of this supplier, which searches the class paths and returns the class paths
	 * that contain the classes found.
	 *
	 * @return the class path hunter
	 */
	public ClassPathHunter getClassPathHunter();

	/**
	 * Returns the {@link ClassPathHelper} of this supplier, which computes the class paths that contain the classes
	 * required by other classes or by source code.
	 *
	 * @return the class path helper
	 */
	public ClassPathHelper getClassPathHelper();

	/**
	 * Returns the {@link FunctionalInterfaceFactory} of this supplier, which creates functional interfaces bound to
	 * methods and constructors.
	 *
	 * @return the functional interface factory
	 */
	public FunctionalInterfaceFactory getFunctionalInterfaceFactory();

	/**
	 * Returns the {@link JavaMemoryCompiler} of this supplier, which compiles source code in memory.
	 *
	 * @return the Java memory compiler
	 */
	public JavaMemoryCompiler getJavaMemoryCompiler();

	/**
	 * Returns the {@link PathHelper} of this supplier, which manages the class paths and the other groups of paths of
	 * the configuration and finds resources in them.
	 *
	 * @return the path helper
	 */
	public PathHelper getPathHelper();

	/**
	 * Returns the {@link PathScannerClassLoader} of this supplier, a class loader that loads classes from paths that it
	 * scans on demand; it is the default class loader of the hunters.
	 *
	 * @return the path scanner class loader
	 */
	public PathScannerClassLoader getPathScannerClassLoader();

	/**
	 * Closes the search results of the hunters of this supplier that have been created.
	 */
	public void closeHuntersSearchResults();

	/**
	 * Resets the class factory of this supplier, if it has been created.
	 *
	 * @param closeClassRetrievers if {@code true}, also closes the class retrievers of the class factory
	 */
	public void resetClassFactory(boolean closeClassRetrievers);

}