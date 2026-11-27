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


import static org.burningwave.core.assembler.StaticComponentContainer.BackgroundExecutor;
import static org.burningwave.core.assembler.StaticComponentContainer.Cache;
import static org.burningwave.core.assembler.StaticComponentContainer.ClassLoaders;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Methods;
import static org.burningwave.core.assembler.StaticComponentContainer.Objects;
import static org.burningwave.core.assembler.StaticComponentContainer.Resources;
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;

import java.io.InputStream;
import java.net.URL;
import java.nio.ByteBuffer;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.burningwave.core.Closeable;
import org.burningwave.core.Component;
import org.burningwave.core.classes.Classes.Loaders.ChangeParentsContext;
import org.burningwave.core.concurrent.QueuedTaskExecutor;
import org.burningwave.core.io.ByteBufferInputStream;


/**
 * A class loader that defines classes from byte codes kept in memory: the byte codes added are defined when their
 * classes are loaded, and the byte codes of the classes defined are kept, so that the class loader supplies them also
 * as resources.
 * <p>
 * The objects that use the class loader can register themselves as its clients: the class loader is closed only when it
 * has no clients, and it can be closed automatically when the last client unregisters itself. A memory class loader
 * that has another memory class loader as parent is registered as a client of it.
 */
@SuppressWarnings("unchecked")
public class MemoryClassLoader extends ClassLoader implements Component, org.burningwave.core.classes.Classes.Loaders.NotificationListenerOfParentsChange {
	Map<String, ByteBuffer> notLoadedByteCodes;
	Map<String, ByteBuffer> loadedByteCodes;
	Map<Object, Object> clients;
	/**
	 * Tells whether the class loader has been closed.
	 */
	protected boolean isClosed;
	private boolean markedAsCloseable;
	String instanceId;
	ClassLoader[] allParents;


	static {
        ClassLoader.registerAsParallelCapable();
    }

	/**
	 * Creates a class loader: if the parent is a memory class loader, the new class loader is registered as a client of
	 * it.
	 *
	 * @param parentClassLoader the parent class loader
	 */
	protected MemoryClassLoader(
		ClassLoader parentClassLoader
	) {
		super(parentClassLoader);
		instanceId = Objects.getCurrentId(this);
		if (parentClassLoader instanceof MemoryClassLoader) {
			((MemoryClassLoader)parentClassLoader).register(this);
		}
		this.notLoadedByteCodes = new ConcurrentHashMap<>();
		this.loadedByteCodes = new ConcurrentHashMap<>();
		this.clients = new ConcurrentHashMap<>();
		ClassLoaders.registerNotificationListenerOfParentsChange(this);
		computeAllParents();
		DebugSupport.register(this);
	}

	private void computeAllParents() {
		Collection<ClassLoader> allParents = ClassLoaders.getAllParents(this);
		this.allParents = allParents.toArray(new ClassLoader[allParents.size()]);
	}

	/**
	 * Updates the list of the parents of this class loader, which it uses to find the resources, when the parent of a
	 * class loader changes.
	 *
	 * @param context the description of the change
	 */
	@Override
	public void receive(ChangeParentsContext context) {
		computeAllParents();
	}

	/**
	 * Creates a class loader.
	 *
	 * @param parentClassLoader the parent class loader
	 * @return the new class loader
	 */
	public static MemoryClassLoader create(ClassLoader parentClassLoader) {
		return new MemoryClassLoader(parentClassLoader);
	}

	/**
	 * Adds the byte code of a class, which is defined when the class is loaded. After the class loader has been closed,
	 * the call is ignored and a warning is logged.
	 *
	 * @param className the name of the class
	 * @param byteCode the byte code of the class
	 */
	public void addByteCode(String className, ByteBuffer byteCode) {
    	try {
			addByteCode0(className, byteCode);
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute addByteCode on class named {} because {} has been closed", className, this.toString());
    		}
    	}
    }

	void addByteCode0(String className, ByteBuffer byteCode) {
		notLoadedByteCodes.put(className, byteCode);
	}

    /**
     * Returns the byte code of a class that has been added and not yet loaded.
     *
     * @param className the name of the class
     * @return an entry with the name and the byte code of the class, or {@code null} if there is no such byte code
     */
    public Map.Entry<String, ByteBuffer> getNotLoadedByteCode(String className) {
    	try {
        	for (Map.Entry<String, ByteBuffer> entry : notLoadedByteCodes.entrySet()){
        	    if (entry.getKey().equals(className)) {
        	    	return entry;
        	    }
        	}
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute getNotLoadedByteCode on class named {} because {} has been closed", className, this.toString());
    		}
    	}
    	return null;
    }

    /**
     * Returns the byte code of a class, whether it has already been loaded or not.
     *
     * @param className the name of the class
     * @return the byte code of the class, or {@code null} if the class loader does not have it
     */
    public ByteBuffer getByteCodeOf(String className) {
    	try {
    		return Optional.ofNullable(notLoadedByteCodes.get(className)).orElseGet(() -> Optional.ofNullable(loadedByteCodes.get(className)).orElseGet(() -> null));
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute getByteCodeOf on class named {} because {} has been closed", className, this.toString());
    		}
    	}
    	return null;
    }

    void addByteCodes(Map<String, ByteBuffer> byteCodes) {
    	try {
    		for (Map.Entry<String, ByteBuffer> clazz : byteCodes.entrySet()) {
    			addByteCode0(
    				clazz.getKey(), clazz.getValue()
    			);
    		}
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute addByteCodes on {} because {} has been closed", byteCodes.toString(), this.toString());
    		}
    	}

    }

    /**
     * Adds the byte codes of some classes, which are defined when the classes are loaded.
     *
     * @param classes the entries with the names and the byte codes of the classes
     */
    public void addByteCodes(Collection<Entry<String, ByteBuffer>> classes) {
    	try {
    		for (Map.Entry<String, ByteBuffer> clazz : classes) {
    			addByteCode0(
    				clazz.getKey(), clazz.getValue()
    			);
    		}
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute addByteCodes on {} because {} has been closed", classes.toString(), this.toString());
    		}
    	}
	}

	/**
	 * Adds the byte codes of some classes, which are defined when the classes are loaded.
	 *
	 * @param classes the entries with the names and the byte codes of the classes
	 */
	public void addByteCodes(Entry<String, ByteBuffer>... classes) {
		try {
    		for (Map.Entry<String, ByteBuffer> clazz : classes) {
    			addByteCode0(
    				clazz.getKey(), clazz.getValue()
    			);
    		}
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute addByteCodes on {} because {} has been closed", classes.toString(), this.toString());
    		}
    	}
	}

	/**
	 * Tells whether a package has been defined in this class loader or in one of its parents.
	 *
	 * @param packageName the name of the package
	 * @return {@code true} if the package has been defined, or if its name is empty
	 */
	public boolean hasPackageBeenDefined(String packageName) {
		return Strings.isEmpty(packageName) || ClassLoaders.retrieveLoadedPackage(this, packageName) != null;
	}

    /**
     * Defines a package as
     * {@link ClassLoader#definePackage(String, String, String, String, String, String, String, URL)} does, but if the
     * package is already defined it returns it instead of throwing an exception.
     *
     * @param packageName the name of the package
     * @param specTitle the title of the specification
     * @param specVersion the version of the specification
     * @param specVendor the vendor of the specification
     * @param implTitle the title of the implementation
     * @param implVersion the version of the implementation
     * @param implVendor the vendor of the implementation
     * @param sealBase the URL to which the package is sealed, or {@code null}
     * @return the package, or {@code null} if the name of the package is empty
     * @throws IllegalArgumentException never, even though it is declared: an existing package is returned
     */
    @Override
    protected Package definePackage(String packageName, String specTitle,
		String specVersion, String specVendor, String implTitle,
		String implVersion, String implVendor, URL sealBase
	) throws IllegalArgumentException {
    	Package pkg = null;
    	if (Strings.isNotEmpty(packageName)) {
    		try {
				pkg = super.definePackage(packageName, specTitle, specVersion, specVendor, implTitle,
		    			implVersion, implVendor, sealBase);
			} catch (IllegalArgumentException exc) {
				ManagedLoggerRepository.logWarn(getClass()::getName, "Package " + packageName + " already defined");
				pkg = ClassLoaders.retrieveLoadedPackage(this, packageName);
			}
    	}
    	return pkg;
    }

	void definePackageOf(Class<?> cls) {
		if (cls.getName().contains(".")) {
			String pckgName = cls.getName().substring(
		    	0, cls.getName().lastIndexOf(".")
		    );
		    if (ClassLoaders.retrieveLoadedPackage(this, pckgName) == null) {
		    	Synchronizer.execute(instanceId + "_" + pckgName, () -> {
		    		if (ClassLoaders.retrieveLoadedPackage(this, pckgName) == null) {
		    			definePackage(pckgName, null, null, null, null, null, null, null);
		    		}
		    	});
			}
		}
	}

    /**
     * Loads a class as {@link ClassLoader#loadClass(String, boolean)} does, then discards the byte code of the class
     * from the ones not yet loaded. If a class of a {@code java.} package cannot be loaded in this way, it is taken
     * from the class loader of this class.
     *
     * @param className the name of the class
     * @param resolve {@code true} to resolve the class
     * @return the class
     * @throws ClassNotFoundException if the class is not found
     */
    @Override
    protected Class<?> loadClass(String className, boolean resolve) throws ClassNotFoundException {
    	Class<?> cls = null;
    	try {
			cls = super.loadClass(className, resolve);
		} catch (Throwable exc) {
			if (className.startsWith("java.")) {
				cls = Driver.getClassByName(
					className, false,
					Classes.getClassLoader(this.getClass()),
					this.getClass()
				);
			} else {
				org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		}
    	removeNotLoadedBytecode(className);
    	return cls;
    }


    /**
     * Loads the class with the name of a given class or, if it cannot be loaded, defines it in this class loader with
     * the byte code of the given class, as {@link Classes.Loaders#loadOrDefine(Class, ClassLoader)} does.
     *
     * @param toLoad the class to load or define
     * @return the class loaded or defined
     * @throws ClassNotFoundException if the class cannot be loaded or defined
     */
    public Class<?> loadOrDefineClass(Class<?> toLoad) throws ClassNotFoundException {
    	return ClassLoaders.loadOrDefine(toLoad, this);
    }

    /**
     * Adds the byte code of a class and loads the class, as
     * {@link Classes.Loaders#loadOrDefineByJavaClass(JavaClass, ClassLoader)} does.
     *
     * @param toLoad the class to load or define
     * @return the class loaded or defined
     * @throws ClassNotFoundException if the class cannot be loaded or defined
     */
    public Class<?> loadOrDefineClass(JavaClass toLoad) throws ClassNotFoundException {
    	return ClassLoaders.loadOrDefineByJavaClass(toLoad, this);
    }

    /**
     * Adds the byte code of a class and loads the class, as
     * {@link Classes.Loaders#loadOrDefineByByteCode(ByteBuffer, ClassLoader)} does.
     *
     * @param byteCode the byte code of the class
     * @return the class loaded or defined
     * @throws ClassNotFoundException if the class cannot be loaded or defined
     */
    public Class<?> loadOrDefineClass(ByteBuffer byteCode) throws ClassNotFoundException {
    	return ClassLoaders.loadOrDefineByByteCode(byteCode, this);
    }


    /**
     * Returns a stream that reads a resource found in the parents of this class loader or, for a class file not found
     * there, the byte code of the class kept by this class loader.
     *
     * @param name the name of the resource
     * @return a stream that reads the resource, or {@code null} if it is not found
     */
    @Override
    public InputStream getResourceAsStream(String name) {
    	InputStream inputStream = Resources.getAsInputStream(name, allParents).getValue();
    	if (inputStream == null && name.endsWith(".class")) {
    		inputStream = getByteCodeAsInputStream(name);
    	}
    	return inputStream;
    }

	/**
	 * Returns a stream that reads the byte code of a class kept by this class loader, whether it has already been
	 * loaded or not.
	 *
	 * @param classRelativePath the relative path of the class file, such as {@code org/example/Service.class}
	 * @return a stream that reads the byte code, or {@code null} if the class loader does not have it
	 */
	protected InputStream getByteCodeAsInputStream(String classRelativePath) {
		if (classRelativePath.endsWith(".class")) {
			ByteBuffer byteCode = getByteCode(classRelativePath);
    		if (byteCode != null) {
	    		return new ByteBufferInputStream(
	    			byteCode
	    		);
    		}
    	}
		return null;
	}

	ByteBuffer getByteCode(String classRelativePath) {
		try {
			String className = classRelativePath.substring(0, classRelativePath.lastIndexOf(".class")).replace("/", ".");
			ByteBuffer byteCode = loadedByteCodes.get(className);
			if (byteCode == null) {
				byteCode = notLoadedByteCodes.get(className);
			}
			return byteCode;
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute getByteCode on {} because {} has been closed", classRelativePath, this.toString());
    		}
    	}
		return null;
	}


    /**
     * Keeps the byte code of a class that has been defined.
     *
     * @param className the name of the class
     * @param byteCode the byte code of the class
     */
    protected void addLoadedByteCode(String className, ByteBuffer byteCode) {
    	try {
    		loadedByteCodes.put(className, byteCode);
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute addLoadedByteCode on {} because {} has been closed", className, this.toString());
    		}
    	}
    }


    /**
     * Defines a class with its byte code added to this class loader, and defines its package if needed. If the class
     * cannot be defined because one of the classes it needs is not found, its byte code is discarded.
     *
     * @param className the name of the class
     * @return the class
     * @throws ClassNotFoundException if this class loader does not have the byte code of the class
     */
	@Override
    protected Class<?> findClass(String className) throws ClassNotFoundException {
		Class<?> cls = null;
		try {
			ByteBuffer byteCode = notLoadedByteCodes.get(className);
			if (byteCode != null) {
				try {
					cls = _defineClass(className, byteCode, null);
	        		definePackageOf(cls);
	        	} catch (NoClassDefFoundError exc) {
	        		String notFoundClassName = Classes.retrieveName(exc);
	        		removeNotLoadedBytecode(className);
	        		logWarn(className,
	        			Strings.compile(
	        				"Could not load class {} because class {} could not be found, so it will be removed: {}",
	        				className, notFoundClassName, exc.toString()
	        			)
	        		);
	    			throw exc;
	        	}
			} else {
        		logWarn(className,
        			Strings.compile(
        				"Bytecode of class {} not found",
        				className
        			)
        		);
			}
		} catch (Throwable exc) {
			if (isClosed) {
        		logWarn(className,
        			Strings.compile(
        				"Could not load class {} because {} has been closed",
        				className,
        				this.toString()
        			)
        		);
			} else {
				throw exc;
			}
		}
		if (cls != null) {
			return cls;
		} else {
			throw new ClassNotFoundException(className);
		}
	}

	/**
	 * Logs a warning about a class.
	 *
	 * @param className the name of the class
	 * @param message the message to log
	 */
	protected void logWarn(String className, String message) {
		ManagedLoggerRepository.logWarn(getClass()::getName, message);
	}

	Class<?> _defineClass(String className, java.nio.ByteBuffer byteCode, ProtectionDomain protectionDomain) {
		synchronized(getClassLoadingLock(className)) {
			Class<?> cls = super.defineClass(className, byteCode, protectionDomain);
			addLoadedByteCode(className, byteCode);
			removeNotLoadedBytecode(className);
			return cls;
		}
	}

	/**
	 * Discards the byte code of a class that has been added and not yet loaded.
	 *
	 * @param className the name of the class
	 */
	public void removeNotLoadedBytecode(String className) {
		try {
			notLoadedByteCodes.remove(className);
    	} catch (Throwable exc) {
    		if (!isClosed) {
    			throw exc;
    		} else {
    			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not execute removeNotLoadedBytecode on class named {} because {} has been closed", className, this.toString());
    		}
    	}
	}


	/*public Set<Class<?>> getLoadedClassesForPackage(Predicate<Package> packagePredicate	) {
		return ClassLoaders.retrieveLoadedClassesForPackage(this, packagePredicate);
	}*/

	Map<String, ByteBuffer> getLoadedBytecodes() {
		return loadedByteCodes;
	}

	/**
	 * Loads all the classes whose byte codes have been added and not yet loaded: a warning is logged for each class
	 * that cannot be loaded.
	 *
	 * @return the classes loaded
	 */
	public Collection<Class<?>> forceBytecodesLoading() {
		Collection<Class<?>> loadedClasses = new HashSet<>();
		for (Map.Entry<String, ByteBuffer> entry : new HashMap<>(notLoadedByteCodes).entrySet()){
			try {
				loadedClasses.add(loadClass(entry.getKey()));
			} catch (Throwable exc) {
				ManagedLoggerRepository.logWarn(getClass()::getName, "Could not load class " + entry.getKey(), exc.getMessage());
			}
		}
		return loadedClasses;
	}

	/**
	 * Discards all the byte codes kept by this class loader: they are replaced by empty collections, and the old ones
	 * are cleared in background.
	 *
	 * @return the task that clears the old collections
	 */
	@Override
	public QueuedTaskExecutor.Task clearInBackground() {
		Map<String, ByteBuffer> notLoadedByteCodes = this.notLoadedByteCodes;
		Map<String, ByteBuffer> loadedByteCodes = this.loadedByteCodes;
		this.notLoadedByteCodes = new HashMap<>();
		this.loadedByteCodes = new HashMap<>();
		return BackgroundExecutor.createTask(task -> {
			IterableObjectHelper.deepClear(notLoadedByteCodes);
			IterableObjectHelper.deepClear(loadedByteCodes);
		}, Thread.MIN_PRIORITY).submit();
	}

	/**
	 * Removes this class loader from the registries and from the caches of the library.
	 */
	protected void unregister() {
		ClassLoaders.unregister(this);
		ClassLoaders.unregisterNotificationListenerOfParentsChange(this);
		Cache.classLoaderForConstructors.remove(this, true);
		Cache.classLoaderForFields.remove(this, true);
		Cache.classLoaderForMethods.remove(this, true);
		Cache.uniqueKeyForFields.remove(this, true);
		Cache.uniqueKeyForConstructors.remove(this, true);
		Cache.uniqueKeyForMethods.remove(this, true);
		Cache.bindedFunctionalInterfaces.remove(this, true);
		Cache.uniqueKeyForExecutableAndMethodHandle.remove(this, true);
	}

	/**
	 * Registers a client of this class loader, which is not closed as long as it has clients.
	 *
	 * @param client the client
	 * @throws IllegalStateException if the class loader has been closed
	 */
	public void register(Object client) {
		Map<Object, Object> clients = this.clients;
		if (!Synchronizer.execute(getOperationId("handleClients"), () -> {
			if (!isClosed) {
				clients.put(client, client);
				return true;
			}
			return false;
		})) {
			throw new IllegalStateException(
				Strings.compile("Could not register client {} to {}: it is closed", client, this)
			);
		}
	}

	/**
	 * Unregisters a client of this class loader: if it was the last client and the class loader has been marked as
	 * closeable, the class loader is closed.
	 *
	 * @param client the client
	 * @return {@code true} if the class loader is closed
	 */
	public boolean unregister(Object client) {
		return unregister(client, false, false);
	}

	/**
	 * Unregisters a client of this class loader: if it was the last client and the closing is requested, or the class
	 * loader has been marked as closeable, the class loader is closed.
	 *
	 * @param client the client
	 * @param close {@code true} to close the class loader if it has no more clients
	 * @return {@code true} if the class loader is closed
	 */
	public boolean unregister(Object client, boolean close) {
		return unregister(client, close, false);
	}

	/**
	 * Unregisters a client of this class loader, optionally marking the class loader as closeable, so that it is closed
	 * when its last client unregisters itself: if it was the last client and the closing is requested, or the class
	 * loader has been marked as closeable, the class loader is closed.
	 *
	 * @param client the client
	 * @param close {@code true} to close the class loader if it has no more clients
	 * @param markAsCloseable {@code true} to mark the class loader as closeable
	 * @return {@code true} if the class loader is closed
	 */
	public boolean unregister(Object client, boolean close, boolean markAsCloseable) {
		if (markAsCloseable) {
			markedAsCloseable = markAsCloseable;
		}
		Map<Object, Object> clients = this.clients;
		return Synchronizer.execute(getOperationId("handleClients"), () -> {
			if (!isClosed) {
				clients.remove(client);
				if (clients.isEmpty() && (close || markedAsCloseable)) {
					close();
					return true;
				}
			}
			return isClosed;
		});
	}

	/**
	 * Closes the class loader if it has no clients: otherwise it logs a warning and tries again in background. When it
	 * is closed, the class loader unregisters itself from its parent, if it is a memory class loader, discards its byte
	 * codes and the list of the classes it has loaded, and removes itself from the registries and from the caches of
	 * the library.
	 */
	@Override
	public void close() {
		closeResources();
	}

	/**
	 * Releases the resources of the class loader, as described in {@link #close()}.
	 *
	 * @return the task that releases the resources
	 */
	protected QueuedTaskExecutor.Task closeResources() {
		return closeResources(MemoryClassLoader.class.getName() + "@" + System.identityHashCode(this), () -> isClosed, task -> {
			if (!Synchronizer.execute(getOperationId("handleClients"), () -> {
				Map<Object, Object> clients = this.clients;
				if (clients != null) {
					int clientSize = clients.size();
					if (clientSize != 0) {
						ManagedLoggerRepository.logWarn(getClass()::getName, "Could not close {} because there are {} registered clients", this, clients.size());
						BackgroundExecutor.createTask(tsk -> close()).submit();
						return false;
					}
				}
				return isClosed = true;
			})) {
				return;
			}
			ClassLoader parentClassLoader = ClassLoaders.getParent(this);
			if (parentClassLoader != null && parentClassLoader instanceof MemoryClassLoader) {
				((MemoryClassLoader)parentClassLoader).unregister(this, true);
			}
			clearInBackground();
			notLoadedByteCodes = null;
			loadedByteCodes = null;
			Driver.getLoadedClassesRetriever(this).clear();
			unregister();
			DebugSupport.unregister(this);
			this.clients.clear();
			this.clients = null;
			if (this.getClass().equals(MemoryClassLoader.class)) {
				ManagedLoggerRepository.logInfo(getClass()::getName, "ClassLoader {} successfully closed", this);
			}
		});
	}

	/**
	 * Helps to find the memory class loaders that are not closed: once enabled, it records where each memory class
	 * loader created afterwards is created and where each of its clients is registered.
	 */
	public static class DebugSupport implements Closeable {
		private static Map<MemoryClassLoader, DebugSupport> INSTANCES;
		private static boolean enabled;

		MemoryClassLoader memoryClassLoader;
		List<StackTraceElement> creationStack;

		private static Map<MemoryClassLoader, DebugSupport> getInstances() {
			if (INSTANCES == null) {
				synchronized(DebugSupport.class) {
					if (INSTANCES == null) {
						INSTANCES = new ConcurrentHashMap<>();
					}
				}
			}
			return INSTANCES;
		}

		static boolean register(MemoryClassLoader classLoader) {
			if (enabled) {
				return getInstances().computeIfAbsent(classLoader, DebugSupport::new) == null;
			}
			return enabled;
		}

		static boolean unregister(MemoryClassLoader classLoader) {
			if (enabled) {
				DebugSupport debugSupport = getInstances().remove(classLoader);
				if (debugSupport != null) {
					debugSupport.close();
				}
				return debugSupport != null;
			}
			return enabled;
		}

		/**
		 * Enables the recording for the memory class loaders created afterwards.
		 */
		public final static void enable() {
			enabled = true;
		}

		private DebugSupport(MemoryClassLoader memoryClassLoader) {
			this.memoryClassLoader = memoryClassLoader;
			StackTraceElement[] stackTraceElements = Thread.currentThread().getStackTrace();
			creationStack = new ArrayList<>();
			boolean exitedFromCostructors = false;
			for (int i = 5; i < stackTraceElements.length; i++) {
				if (exitedFromCostructors) {
					creationStack.add(stackTraceElements[i]);
				} else if (!stackTraceElements[i].getMethodName().equals("<init>")) {
					exitedFromCostructors = true;
					creationStack.add(stackTraceElements[i]);
				}
			}
			memoryClassLoader.clients = new ConcurrentHashMap<Object, Object>() {

				private static final long serialVersionUID = -1409968440852414035L;

				@Override
				public Object put(Object client, Object clientRef) {
					super.put(client, Methods.retrieveExternalCallersInfo());
					return client;
				};

			};
		}

		private String getInfos() {
			return Strings.compile(
				"\t{} {} and was created at:\n\n\t\t{}\n\n\t\t\tclients:\n\n\t\t\t\t{}",
				memoryClassLoader,
				memoryClassLoader.isClosed? "is closed" : "is not closed",
				String.join("\n\t\t", creationStack.stream().map(sE -> sE.toString()).collect(Collectors.toList())),
				memoryClassLoader.clients.isEmpty() ?
					"none" :
					String.join("\n\n\t\t\t\t", memoryClassLoader.clients.entrySet().stream().map(cSE ->
						cSE.getKey() + " was registered at:\n\n\t\t\t\t\t" + String.join("\n\t\t\t\t\t", ((List<StackTraceElement>)cSE.getValue()).stream().map(sE -> sE.toString()).collect(Collectors.toList()))
					).collect(Collectors.toList()))
			);
		}

		/**
		 * Logs, for each memory class loader recorded, whether it is closed, where it was created and where its clients
		 * were registered.
		 */
		public final static void logAllInstancesInfo() {
			if (INSTANCES != null && INSTANCES.size() > 0) {
				ManagedLoggerRepository.logInfo(
					MemoryClassLoader.class::getName, "\n\n\nMemory class loaders: {}\n\n{}\n\n",
					INSTANCES.size(),
					String.join("\n\n", INSTANCES.values().stream().map(mCL -> mCL.getInfos()).collect(Collectors.toList()))
				);
			}
		}

		/**
		 * Releases the information recorded for a class loader.
		 */
		@Override
		public void close() {
			creationStack.clear();
			creationStack = null;
			memoryClassLoader = null;
		}
	}
}
