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

import static org.burningwave.core.assembler.StaticComponentContainer.BufferHandler;
import static org.burningwave.core.assembler.StaticComponentContainer.Cache;
import static org.burningwave.core.assembler.StaticComponentContainer.ClassLoaders;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.Constructors;
import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.Fields;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Methods;
import static org.burningwave.core.assembler.StaticComponentContainer.Objects;
import static org.burningwave.core.assembler.StaticComponentContainer.Paths;
import static org.burningwave.core.assembler.StaticComponentContainer.Resources;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.burningwave.core.Closeable;
import org.burningwave.core.assembler.StaticComponentContainer;
import org.burningwave.core.classes.Fields.NoSuchFieldException;
import org.burningwave.core.function.Executor;
import org.burningwave.core.io.FileSystemItem;

/**
 * Utility methods for classes, such as retrieving the class loader or the byte code of a class, and the declared
 * members of a class, which are cached by class loader. The component is supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#Classes}; the nested {@link Loaders} component, which
 * works on the class loaders, is supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#ClassLoaders}.
 */
@SuppressWarnings({"unchecked", "resource"})
public class Classes implements MembersRetriever {
	Field[] emtpyFieldsArray;
	Method[] emptyMethodsArray;
	Constructor<?>[] emptyConstructorsArray;


	private Classes() {
		emtpyFieldsArray = new Field[]{};
		emptyMethodsArray = new Method[]{};
		emptyConstructorsArray = new Constructor<?>[]{};
	}

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Classes}.
	 *
	 * @return the new component
	 */
	public static Classes create() {
		return new Classes();
	}

	/**
	 * Returns the class of an object.
	 *
	 * @param <T> the type of the object
	 * @param object the object
	 * @return the class of the object, or {@code null} if the object is {@code null}
	 */
	public <T> Class<T> retrieveFrom(Object object) {
		return object != null ? (Class<T>)object.getClass() : null;
	}

	/**
	 * Returns the classes of some objects.
	 *
	 * @param objects the objects
	 * @return the classes of the objects, with {@code null} for the {@code null} objects, or an array with a single
	 * {@code null} element if the array of the objects is {@code null}
	 */
	public Class<?>[] retrieveFrom(Object... objects) {
		Class<?>[] classes = null;
		if (objects != null) {
			classes = new Class[objects.length];
			for (int i = 0; i < objects.length; i++) {
				if (objects[i] != null) {
					classes[i] = retrieveFrom(objects[i]);
				}
			}
		} else {
			classes = new Class[]{null};
		}
		return classes;
	}

	/**
	 * Extracts the name of a class from the message of an exception thrown because the class is not found or cannot be
	 * initialized, such as a {@link NoClassDefFoundError}: the slashes of the name are converted into dots.
	 *
	 * @param exc the exception
	 * @return the name of the class, or {@code null} if the message does not end with a single class name
	 */
	public String retrieveName(Throwable exc) {
		String className = exc.getMessage();
		if (className != null) {
			if (className.contains("Could not initialize class ")) {
				className = className.replace("Could not initialize class ", "");
			}
			if (className.contains("NoClassDefFoundError: ")) {
				className = className.substring(className.lastIndexOf("NoClassDefFoundError: ") + "NoClassDefFoundError: ".length());
			}
			if (className.contains("class: ")) {
				className = className.substring(className.lastIndexOf("class: ") + "class: ".length());
			}
			return className.contains(" ")? null : className.replace("/", ".");
		}
		return className;
	}

	/**
	 * Extracts, as {@link #retrieveName(Throwable)} does, the names of the classes from the messages of an exception
	 * and of its causes.
	 *
	 * @param exc the exception
	 * @return the names of the classes, in the order of the causes
	 */
	public Collection<String> retrieveNames(Throwable exc) {
		Collection<String> classesName = new LinkedHashSet<>();
		Optional.ofNullable(retrieveName(exc)).map(classesName::add);
		if (exc.getCause() != null) {
			classesName.addAll(retrieveNames(exc.getCause()));
		}
		return classesName;
	}

	/**
	 * Returns the name of the package of a class.
	 *
	 * @param className the name of the class
	 * @return the name of the package, or {@code null} if the class is in the unnamed package
	 */
	public String retrievePackageName(String className) {
		String packageName = null;
		if (className.contains(("."))) {
			packageName = className.substring(0, className.lastIndexOf("."));
		}
		return packageName;
	}

	/**
	 * Returns the simple name of a class: the part of the name after the last dot and after the last {@code $}.
	 *
	 * @param className the name of the class
	 * @return the simple name of the class
	 */
	public String retrieveSimpleName(String className) {
		String classSimpleName = null;
		if (className.contains(("."))) {
			classSimpleName = className.substring(className.lastIndexOf(".")+1);
		} else {
			classSimpleName = className;
		}
		if (classSimpleName.contains("$")) {
			classSimpleName = classSimpleName.substring(classSimpleName.lastIndexOf("$")+1);
		}
		return classSimpleName;
	}

	/**
	 * Returns the relative path of the class file of a class, built from the name of its package and from its simple
	 * name, as in {@code org/example/Service.class}.
	 *
	 * @param cls the class
	 * @return the relative path of the class file
	 */
	public String toPath(Class<?> cls) {
		String path = cls.getSimpleName().replace(".", "$");
		Package pckg = cls.getPackage();
		if (pckg != null) {
			path = pckg.getName().replace(".", "/") + "/" + path + ".class";
		}
		return path;
	}

	/**
	 * Converts the name of a class into a path, by replacing the dots with slashes: no extension is added.
	 *
	 * @param className the name of the class
	 * @return the path
	 */
	public String toPath(String className) {
		return className.replace(".", "/");
	}

	/**
	 * Returns the class loader of a class.
	 *
	 * @param cls the class
	 * @return the class loader of the class, or the system class loader for the classes loaded by the bootstrap class
	 * loader
	 */
	public ClassLoader getClassLoader(Class<?> cls) {
		ClassLoader clsLoader = cls.getClassLoader();
		if (clsLoader == null) {
			clsLoader = ClassLoader.getSystemClassLoader();
		}
		return clsLoader;
	}

	/**
	 * Returns the byte code of a class, read as a resource of its class loader. If the byte code cannot be found, it
	 * throws a {@link NullPointerException}.
	 *
	 * @param cls the class
	 * @return the byte code of the class, or {@code null} for a primitive type
	 */
	public ByteBuffer getByteCode(Class<?> cls) {
		if (cls.isPrimitive()) {
			return null;
		}
		ClassLoader clsLoader = getClassLoader(cls);
		try (InputStream inputStream = clsLoader.getResourceAsStream(
			cls.getName().replace(".", "/") + ".class"
		)) {
			try {
				return Streams.toByteBuffer(inputStream);
			} catch (NullPointerException exc) {
				if (inputStream == null) {
					try (InputStream inputStreamTwo = Resources.getAsInputStream(
						cls.getName().replace(".", "/") + ".class",
						clsLoader,
						false
					).getValue()) {;
						return Streams.toByteBuffer(
							java.util.Objects.requireNonNull(inputStreamTwo, "Could not acquire bytecode for class " + cls.getName())
						);
					}
				}
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		} catch (IOException exc) {
			return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}

	/**
	 * Creates an instance through a constructor: if the constructor cannot be invoked through reflection, for example
	 * because it is not accessible, it is invoked through the driver.
	 *
	 * @param <T> the type of the instance
	 * @param ctor the constructor
	 * @param params the arguments of the constructor; a {@code null} array is passed as a single {@code null} argument
	 * @return the new instance
	 */
	public <T> T newInstance(Constructor<T> ctor, Object... params) {
		if (params == null) {
			params = new Object[] {null};
		}
		try {
			return ctor.newInstance(params);
		} catch (Throwable exc) {
			return Driver.newInstance(ctor, params);
		}
	}

	@Override
	public Field[] getDeclaredFields(Class<?> cls)  {
		return Cache.classLoaderForFields.getOrUploadIfAbsent(
			getClassLoader(cls), getCacheKey(cls),
			() -> {
				try {
					return Driver.getDeclaredFields(cls);
				} catch (Throwable exc) {
					ManagedLoggerRepository.logWarn(getClass()::getName, "Could not retrieve fields of class {}. Cause: {}", cls.getName(), exc.getMessage());
					return emtpyFieldsArray;
				}
			}
		);
	}

	@Override
	public <T> Constructor<T>[] getDeclaredConstructors(Class<T> cls)  {
		return (Constructor<T>[]) Cache.classLoaderForConstructors.getOrUploadIfAbsent(
			getClassLoader(cls), getCacheKey(cls),
			() -> {
				try {
					return Driver.getDeclaredConstructors(cls);
				} catch (Throwable exc) {
					ManagedLoggerRepository.logWarn(getClass()::getName, "Could not retrieve constructors of class {}. Cause: {}", cls.getName(), exc.getMessage());
					return emptyConstructorsArray;
				}
			}
		);
	}

	@Override
	public Method[] getDeclaredMethods(Class<?> cls)  {
		return Cache.classLoaderForMethods.getOrUploadIfAbsent(
			getClassLoader(cls), getCacheKey(cls),
			() -> {
				try {
					return Driver.getDeclaredMethods(cls);
				} catch (Throwable exc) {
					ManagedLoggerRepository.logWarn(getClass()::getName, "Could not retrieve methods of class {}. Cause: {}", cls.getName(), exc.getMessage());
					return emptyMethodsArray;
				}
			}
		);
	}

	String getCacheKey(Class<?> cls) {
		return cls.getName().replace(".", "/");
	}

	/**
	 * Tells whether a class has been loaded by a class loader or by one of its parents.
	 *
	 * @param cls the class
	 * @param classLoader the class loader
	 * @return {@code true} if the class has been loaded by the class loader or by one of its parents
	 */
	public boolean isLoadedBy(Class<?> cls, ClassLoader classLoader) {
		ClassLoader parentClassLoader = null;
		if (cls.getClassLoader() == classLoader) {
			return true;
		} else if (classLoader != null && (parentClassLoader = ClassLoaders.getParent(classLoader)) != null) {
			return isLoadedBy(cls, parentClassLoader);
		} else {
			return false;
		}
	}

	/**
	 * Tells whether a class is assignable from another one, as {@link Class#isAssignableFrom(Class)} does, after
	 * replacing the primitive types with their wrappers.
	 *
	 * @param cls_01 the class to which the other one is assigned
	 * @param cls_02 the class to assign
	 * @return {@code true} if the second class is assignable to the first one
	 */
	public boolean isAssignableFrom(Class<?> cls_01, Class<?> cls_02) {
		return getClassOrWrapper(cls_01).isAssignableFrom(getClassOrWrapper(cls_02));
	}

	/**
	 * Returns the wrapper of a primitive type, or the class itself if it is not a primitive type.
	 *
	 * @param cls the class
	 * @return the wrapper of the primitive type, or the class itself
	 */
	public Class<?> getClassOrWrapper(Class<?> cls) {
		return io.github.toolfactory.jvm.util.Classes.getClassOrWrapper(cls);
	}

	/**
	 * Returns a function that reads the elements of an array by index, also when the array has a primitive component
	 * type.
	 *
	 * @param <I> the type of the array
	 * @param items the array
	 * @return the function that receives an index and returns the element at that index
	 */
	public <I> Function<Integer, ?> buildArrayValueRetriever(I items) {
		Class<?> componentType = items.getClass().getComponentType();
		if (componentType.isPrimitive()) {
			if (componentType == Short.TYPE) {
				short[] itemArray = (short[])items;
				return index -> itemArray[index];
			} else if (componentType == Integer.TYPE) {
				int[] itemArray = (int[])items;
				return index -> itemArray[index];
			} else if (componentType == Long.TYPE) {
				long[] itemArray = (long[])items;
				return index -> itemArray[index];
			} else if (componentType == Float.TYPE) {
				float[] itemArray = (float[])items;
				return index -> itemArray[index];
			} else if (componentType == Double.TYPE) {
				double[] itemArray = (double[])items;
				return index -> itemArray[index];
			} else if (componentType == Boolean.TYPE) {
				boolean[] itemArray = (boolean[])items;
				return index -> itemArray[index];
			} else if (componentType == Byte.TYPE) {
				byte[] itemArray = (byte[])items;
				return index -> itemArray[index];
			} else if (componentType == Character.TYPE) {
				char[] itemArray = (char[])items;
				return index -> itemArray[index];
			}
		}
		I[] itemArray = (I[])items;
		return index -> itemArray[index];
	}

	/**
	 * Returns the component type of the innermost dimension of an array type, such as {@code String} for
	 * {@code String[][]}.
	 *
	 * @param cls the array type
	 * @return the component type
	 * @throws IllegalArgumentException if the class is not an array type
	 */
	public Class<?> getComponentType(Class<?> cls) {
		if (!cls.isArray()) {
			throw new IllegalArgumentException(Strings.compile("{} is not an array type", cls.getName()));
		}
		while ((cls = cls.getComponentType()).isArray()) {}
		return cls;
	}

	/**
	 * Utility methods for class loaders: it changes the parent of a class loader, also of the builtin class loaders of
	 * Java 9 and later, adds class paths to it, finds the paths that it loads, and loads or defines classes in it. The
	 * component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#ClassLoaders}.
	 */
	public static class Loaders implements Closeable {
		/**
		 * The internal maps of the packages defined in the class loaders, cached by class loader.
		 */
		protected Map<ClassLoader, Map<String, ?>> classLoadersPackages;
		/**
		 * The method handles of the methods of the class loaders, cached by name.
		 */
		protected Map<String, MethodHandle> classLoadersMethods;
		/**
		 * The field that holds the parent of a builtin class loader, or {@code null} on Java 8.
		 */
		protected Field builtinClassLoaderClassParentField;
		/**
		 * The listeners notified when this component changes the parent of a class loader.
		 */
		protected Collection<NotificationListenerOfParentsChange> registeredNotificationListenerOfParentsChange;

		private Loaders() {
			this.classLoadersPackages = new HashMap<>();
			this.classLoadersMethods = new HashMap<>();
			Class<?> builtinClassLoaderClass = Driver.getBuiltinClassLoaderClass();
			if (builtinClassLoaderClass != null) {
				this.builtinClassLoaderClassParentField = Fields.findFirstAndMakeItAccessible(builtinClassLoaderClass, "parent", builtinClassLoaderClass);
			}
			registeredNotificationListenerOfParentsChange = ConcurrentHashMap.newKeySet();

			//Preload required for the setAsMaster method
			@SuppressWarnings("unused")
			Class<?> cls = ChangeParentsContext.class;
			cls = ChangeParentsContext.Elements.class;
		}

		/**
		 * Creates the component. Usually it is not called directly: the component is supplied by
		 * {@link org.burningwave.core.assembler.StaticComponentContainer#ClassLoaders}.
		 *
		 * @return the new component
		 */
		public static Loaders create() {
			return new Loaders();
		}

		/**
		 * Registers a listener notified when this component changes the parent of a class loader.
		 *
		 * @param listener the listener
		 */
		public void registerNotificationListenerOfParentsChange(NotificationListenerOfParentsChange listener) {
			synchronized (registeredNotificationListenerOfParentsChange) {
				this.registeredNotificationListenerOfParentsChange.add(listener);
			}
		}

		private void notifyParentsChange(ChangeParentsContext context) {
			Iterator<NotificationListenerOfParentsChange> itr = this.registeredNotificationListenerOfParentsChange.iterator();
			while (itr.hasNext()) {
				NotificationListenerOfParentsChange listener = itr.next();
				try {
					listener.receive(context);
				} catch (Throwable exc) {
					ManagedLoggerRepository.logError(
						getClass()::getName, "Could not notify parent change to listener {}", exc, listener
					);
				}
			}
		}

		/**
		 * Unregisters a listener of the changes of the parents.
		 *
		 * @param listener the listener
		 */
		public void unregisterNotificationListenerOfParentsChange(NotificationListenerOfParentsChange listener) {
			synchronized (registeredNotificationListenerOfParentsChange) {
				this.registeredNotificationListenerOfParentsChange.remove(listener);
			}
		}

		/**
		 * Returns the parents of a class loader, from the nearest to the farthest.
		 *
		 * @param classLoader the class loader
		 * @return the parents of the class loader
		 */
		public Collection<ClassLoader> getAllParents(ClassLoader classLoader) {
			return getHierarchy(classLoader, false);
		}

		/**
		 * Returns a class loader followed by its parents, from the nearest to the farthest.
		 *
		 * @param classLoader the class loader
		 * @return the class loader and its parents
		 */
		public Collection<ClassLoader> getHierarchy(ClassLoader classLoader) {
			return getHierarchy(classLoader, true);
		}

		private  Collection<ClassLoader> getHierarchy(ClassLoader classLoader, boolean includeClassLoader) {
			Collection<ClassLoader> classLoaders = new LinkedHashSet<>();
			if (includeClassLoader) {
				classLoaders.add(classLoader);
			}
			while ((classLoader = getParent(classLoader)) != null) {
				classLoaders.add(classLoader);
			}
			return classLoaders;
		}

		/**
		 * Sets a class loader as the parent of the {@linkplain #getMaster(ClassLoader) master} of another class loader,
		 * as {@link #setAsParent(ClassLoader, ClassLoader)} does.
		 *
		 * @param classLoader the class loader whose master receives the new parent
		 * @param futureParent the new parent
		 * @return a function that, applied to {@code true}, restores the previous parents; in any case it returns the
		 * previous parent of the master
		 */
		public Function<Boolean, ClassLoader> setAsMaster(ClassLoader classLoader, ClassLoader futureParent) {
			return setAsParent(getMaster(classLoader), futureParent);
		}

		/**
		 * Sets a class loader as the parent of another one, keeping the previous hierarchy, as
		 * {@link #setAsParent(ClassLoader, ClassLoader, boolean)} does.
		 *
		 * @param target the class loader that receives the new parent
		 * @param originalFutureParent the new parent
		 * @return a function that, applied to {@code true}, restores the previous parents; in any case it returns the
		 * previous parent of the target
		 */
		public Function<Boolean, ClassLoader> setAsParent(ClassLoader target, ClassLoader originalFutureParent) {
			return setAsParent(target, originalFutureParent, true);
		}

		/**
		 * Sets a class loader as the parent of another one, by changing the internal state of the target, and notifies
		 * the registered listeners. If the hierarchy is kept and both the previous and the new parent are not
		 * {@code null}, the previous parent becomes the parent of the {@linkplain #getMaster(ClassLoader) master} of
		 * the new parent, so that the target still reaches its previous parents. A new parent of a builtin class loader
		 * is first converted with {@link #convertToBuiltinClassLoader(ClassLoader)}.
		 *
		 * @param target the class loader that receives the new parent
		 * @param newParent the new parent
		 * @param mantainHierarchy {@code true} to keep the previous parents above the new one
		 * @return a function that, applied to {@code true}, restores the previous parents; in any case it returns the
		 * previous parent of the target
		 * @throws IllegalArgumentException if the new parent is the target itself or its current parent
		 */
		public Function<Boolean, ClassLoader> setAsParent(ClassLoader target, ClassLoader newParent, boolean mantainHierarchy) {
			if (target == newParent) {
				throw new IllegalArgumentException("The target cannot be the same instance");
			}
			ClassLoader oldParent = getParent(target);
			if (oldParent == newParent) {
				throw new IllegalArgumentException("The new parent cannot be the same of the old parent");
			}
			return Synchronizer.execute(Objects.getId(target), () -> {
				return Synchronizer.execute(Objects.getIdOrUUIDIfNull(newParent), () -> {
					if (mantainHierarchy) {
						AtomicReference<Function<Boolean, ClassLoader>> resetterOne = new AtomicReference<>();
						if (oldParent != null && newParent != null) {
							ClassLoader masterClassLoaderOfOriginalFutureParent = getMaster(newParent);
							if (masterClassLoaderOfOriginalFutureParent != newParent) {
								resetterOne.set(setAsParent0(masterClassLoaderOfOriginalFutureParent, oldParent));
							} else {
								resetterOne.set(setAsParent0(newParent, oldParent));
							}

						}
						Function<Boolean, ClassLoader> resetterTwo = setAsParent0(target, newParent);
						return resetterOne.get() != null ? (Function<Boolean, ClassLoader>)(reset) -> {
							return Synchronizer.execute(Objects.getId(target), () -> {
								return Synchronizer.execute(Objects.getIdOrUUIDIfNull(newParent), () -> {
									ClassLoader targetExParent = resetterTwo.apply(reset);
									resetterOne.get().apply(reset);
									return targetExParent;
								});
							});
						} : resetterTwo;

					} else {
						return setAsParent0(target, newParent);
					}
				});
			});
		}

		private Function<Boolean, ClassLoader> setAsParent0(ClassLoader target, ClassLoader originalFutureParent) {
			if (Driver.isClassLoaderDelegate(target)) {
				return setAsParent(Fields.getDirect(target, "classLoader"), originalFutureParent);
			}
			ClassLoader futureParentTemp = originalFutureParent;
			if (Driver.isBuiltinClassLoader(target) && futureParentTemp != null) {
				futureParentTemp = convertToBuiltinClassLoader(futureParentTemp);
			}
			ClassLoader targetExParent = Fields.get(target, "parent");
			ClassLoader futureParent = futureParentTemp;
			checkAndRegisterOrUnregisterMemoryClassLoaders(target, targetExParent, originalFutureParent);
			Fields.setDirect(target, "parent", futureParent);
			notifyParentsChange(
				new ChangeParentsContext(
					target, futureParent, targetExParent
				)
			);
			return (reset) -> {
				if (reset) {
					Synchronizer.execute(Objects.getId(target), () -> {
						Synchronizer.execute(Objects.getIdOrUUIDIfNull(originalFutureParent), () -> {
							checkAndRegisterOrUnregisterMemoryClassLoaders(target, originalFutureParent, targetExParent);
							Fields.setDirect(target, "parent", targetExParent);
							notifyParentsChange(
								new ChangeParentsContext(
									target, targetExParent, futureParent
								)
							);
						});
					});
				}
				return targetExParent;
			};
		}

		private void checkAndRegisterOrUnregisterMemoryClassLoaders(ClassLoader target, ClassLoader exParent, ClassLoader futureParent) {
			if (Driver.isClassLoaderDelegate(target)) {
				target = Fields.getDirect(target, "classLoader");
			}
			if (exParent != null && Driver.isClassLoaderDelegate(exParent)) {
				exParent = Fields.getDirect(exParent, "classLoader");
			}
			if (Driver.getBuiltinClassLoaderClass() != null && futureParent != null && Driver.isClassLoaderDelegate(futureParent)) {
				futureParent = Fields.getDirect(futureParent, "classLoader");
			}
			MemoryClassLoader exParentMC = exParent instanceof MemoryClassLoader? (MemoryClassLoader)exParent : null;
			MemoryClassLoader futureParentMC = futureParent instanceof MemoryClassLoader? (MemoryClassLoader)futureParent : null;
			MemoryClassLoader targetMemoryClassLoader = target instanceof MemoryClassLoader? (MemoryClassLoader)target : null;
			if (targetMemoryClassLoader != null) {
				if (futureParentMC != null) {
					futureParentMC.register(targetMemoryClassLoader);
				}
				if (exParentMC != null) {
					exParentMC.unregister(targetMemoryClassLoader);
				}
			}
		}

		/**
		 * Returns a builtin class loader, which can be the parent of a builtin class loader of Java 9 and later: the
		 * class loader itself if it is already a builtin class loader, otherwise a new instance of the class loader
		 * delegate defined by the driver, which delegates the loading of the classes to the given class loader.
		 *
		 * @param classLoader the class loader
		 * @return the builtin class loader, or {@code null} on Java 8
		 */
		public ClassLoader convertToBuiltinClassLoader(ClassLoader classLoader) {
			if (Driver.getBuiltinClassLoaderClass() == null ) {
				return null;
			}
			if (Driver.isBuiltinClassLoader(classLoader)) {
				return classLoader;
			}
			try {
				return Constructors.newInstanceDirectOf(
					Driver.getClassLoaderDelegateClass(),
					null,
					classLoader,
					Methods.findFirstDirectHandle(
						MethodCriteria.byScanUpTo(
							cls -> cls.getName().equals(ClassLoader.class.getName())
						).name(
							"loadClass"::equals
						).and().parameterTypesAreAssignableFrom(
							String.class, boolean.class
						), classLoader.getClass()
					)
				);
			} catch (Throwable exc) {
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		}

		/**
		 * Returns the parent of a class loader, read from the internal state of the builtin class loaders and from the
		 * delegated class loader of a class loader delegate.
		 *
		 * @param classLoader the class loader
		 * @return the parent of the class loader, or {@code null} if it has none
		 */
		public ClassLoader getParent(ClassLoader classLoader) {
			if (Driver.isClassLoaderDelegate(classLoader)) {
				return getParent(Fields.getDirect(classLoader, "classLoader"));
			} else if (Driver.isBuiltinClassLoader(classLoader)) {
				return Executor.get(() ->(ClassLoader) builtinClassLoaderClassParentField.get(classLoader));
			} else {
				return classLoader.getParent();
			}
		}

		/**
		 * Returns the class loader at the top of the hierarchy of a class loader: its farthest parent, or the class
		 * loader itself if it has no parent.
		 *
		 * @param classLoader the class loader
		 * @return the master of the class loader
		 */
		public  ClassLoader getMaster(ClassLoader classLoader) {
			ClassLoader parentClassLoader = null;
			while ((parentClassLoader = getParent(classLoader)) != null) {
				classLoader = parentClassLoader;
			}
			return classLoader;
		}

		/**
		 * Returns a method handle of the method {@code definePackage} of a class loader, with the parameters of
		 * {@link ClassLoader#definePackage(String, String, String, String, String, String, String, URL)}; the method
		 * handles are cached by class.
		 *
		 * @param classLoader the class loader
		 * @return the method handle
		 */
		public MethodHandle getDefinePackageMethod(ClassLoader classLoader) {
			return getMethod(
				classLoader.getClass().getName() + "_" + "definePackage",
				() -> findDefinePackageMethodAndMakeItAccesible(classLoader)
			);
		}

		private MethodHandle findDefinePackageMethodAndMakeItAccesible(ClassLoader classLoader) {
			return Methods.findFirstDirectHandle(
				MethodCriteria.byScanUpTo((cls) ->
					cls.getName().equals(ClassLoader.class.getName())
				).name(
					"definePackage"::equals
				).and().parameterTypesAreAssignableFrom(
					String.class, String.class, String.class, String.class,
					String.class, String.class, String.class, URL.class
				), classLoader.getClass()
			);
		}

		/**
		 * Returns a method handle of the method that defines a class from a {@link ByteBuffer} in a class loader:
		 * {@code defineClass(String, ByteBuffer, ProtectionDomain)} or, for a {@link MemoryClassLoader}, its internal
		 * method that also keeps the byte code.
		 *
		 * @param classLoader the class loader
		 * @return the method handle
		 */
		public MethodHandle getDefineClassMethod(ClassLoader classLoader) {
			return getMethod(
				Classes.getClassLoader(classLoader.getClass()) + "_" + classLoader + "_" +  "defineClass",
				() -> findDefineClassMethodAndMakeItAccesible(classLoader)
			);
		}

		Object getClassLoadingLock(ClassLoader classLoader, String className) {
			try {
				return getGetClassLoadingLockMethod(classLoader).invokeWithArguments(classLoader, className);
			} catch (Throwable exc) {
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		}

		/**
		 * Returns a method handle of the method {@code getClassLoadingLock} of a class loader.
		 *
		 * @param classLoader the class loader
		 * @return the method handle
		 */
		public MethodHandle getGetClassLoadingLockMethod(ClassLoader classLoader) {
			return getMethod(
				Classes.getClassLoader(classLoader.getClass()) + "_" + classLoader + "_" +  "getClassLoadingLock",
				() -> findGetClassLoadingLockMethodAndMakeItAccesible(classLoader)
			);
		}

		private MethodHandle findDefineClassMethodAndMakeItAccesible(ClassLoader classLoader) {
			return Methods.findFirstDirectHandle(
				MethodCriteria.byScanUpTo((cls) -> cls.getName().equals(ClassLoader.class.getName())).name(
					(classLoader instanceof MemoryClassLoader? "_defineClass" : "defineClass")::equals
				).and().parameterTypes(params ->
					params.length == 3
				).and().parameterTypesAreAssignableFrom(
					String.class, ByteBuffer.class, ProtectionDomain.class
				).and().returnType((cls) -> cls.getName().equals(Class.class.getName())),
				classLoader.getClass()
			);
		}

		private MethodHandle findGetClassLoadingLockMethodAndMakeItAccesible(ClassLoader classLoader) {
			return Methods.findFirstDirectHandle(
				MethodCriteria.byScanUpTo((cls) -> cls.getName().equals(ClassLoader.class.getName())).name(
					"getClassLoadingLock"::equals
				).and().parameterTypes(params ->
					params.length == 1
				).and().parameterTypesAreAssignableFrom(
					String.class
				),
				classLoader.getClass()
			);
		}

		private MethodHandle getMethod(String key, Supplier<MethodHandle> methodSupplier) {
			MethodHandle method = classLoadersMethods.get(key);
			if (method == null) {
				synchronized (classLoadersMethods) {
					method = classLoadersMethods.get(key);
					if (method == null) {
						classLoadersMethods.put(key, method = methodSupplier.get());
					}
				}
			}
			return method;
		}

		/**
		 * Returns the internal map of the packages defined in a class loader, by name. If the map is not found, it
		 * throws an {@link Exception}, even though it does not declare it.
		 *
		 * @param classLoader the class loader
		 * @return the map of the packages
		 */
		public Map<String, ?> retrieveLoadedPackages(ClassLoader classLoader) {
			Map<String, ?> packages = classLoadersPackages.get(classLoader);
			if (packages == null) {
				synchronized (classLoadersPackages) {
					packages = classLoadersPackages.get(classLoader);
					if (packages == null) {
						classLoadersPackages.put(classLoader, (packages = Driver.retrieveLoadedPackages(classLoader)));
					}
				}

			}
			if (packages == null) {
				org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Could not find packages Map on {}", classLoader);
			}
			return packages;

		}

		/**
		 * Loads the class described by a {@link JavaClass} in a class loader or, if it cannot be loaded, defines it
		 * with its byte code, together with its package. A {@link MemoryClassLoader} receives the byte code and loads
		 * the class.
		 *
		 * @param <T> the type of the class
		 * @param javaClass the class to load or define
		 * @param classLoader the class loader
		 * @return the class
		 * @throws ClassNotFoundException if the class cannot be loaded nor defined
		 */
		public <T> Class<T> loadOrDefineByJavaClass(
			JavaClass javaClass,
			ClassLoader classLoader
		) throws ClassNotFoundException {
			Map<String, JavaClass> repository = new HashMap<>();
			repository.put(javaClass.getName(), javaClass);
			return loadOrDefineByJavaClass(javaClass.getName(), repository, classLoader);
		}


		/**
		 * Loads a class in a class loader or, if it cannot be loaded, defines it with its byte code taken from a
		 * repository, together with its package: the classes that it needs and that are not found are defined in the
		 * same way from the repository. A {@link MemoryClassLoader} receives all the byte codes of the repository and
		 * loads the class.
		 *
		 * @param <T> the type of the class
		 * @param className the name of the class
		 * @param byteCodes the repository of the classes, by name
		 * @param classLoader the class loader
		 * @return the class
		 * @throws ClassNotFoundException if the class, or a class that it needs, cannot be loaded nor defined
		 */
		public <T> Class<T> loadOrDefineByJavaClass(
			String className,
			Map<String, JavaClass> byteCodes,
			ClassLoader classLoader
		) throws ClassNotFoundException {
			if (!(classLoader instanceof MemoryClassLoader)) {
				return loadOrDefineByByteCode(
					className, clsName -> byteCodes.get(clsName).getByteCode(), classLoader,
					getDefineClassMethod(classLoader), getDefinePackageMethod(classLoader)
				);
			} else {
				for (Map.Entry<String, JavaClass> clazz : byteCodes.entrySet()) {
					((MemoryClassLoader)classLoader).addByteCode(
						clazz.getKey(), clazz.getValue().getByteCode()
					);
				}
				return (Class<T>) classLoader.loadClass(className);
			}
		}

		/**
		 * Loads the class of a byte code in a class loader or, if it cannot be loaded, defines it with the byte code,
		 * together with its package. A {@link MemoryClassLoader} receives the byte code and loads the class.
		 *
		 * @param byteCode the byte code of the class
		 * @param classLoader the class loader
		 * @return the class
		 * @throws ClassNotFoundException if the class cannot be loaded nor defined
		 */
		public Class<?> loadOrDefineByByteCode(ByteBuffer byteCode, ClassLoader classLoader) throws ClassNotFoundException {
			Map<String, JavaClass> repository = new HashMap<>();
			return JavaClass.extractByUsing(byteCode, javaClass -> {
				repository.put(javaClass.getName(), javaClass);
				return loadOrDefineByJavaClass(javaClass.getName(), repository, classLoader);
			});
		}

		/**
		 * Loads a class in a class loader or, if it cannot be loaded, defines it with its byte code taken from a
		 * repository, together with its package: the classes that it needs and that are not found are defined in the
		 * same way from the repository. A {@link MemoryClassLoader} receives all the byte codes of the repository and
		 * loads the class.
		 *
		 * @param <T> the type of the class
		 * @param className the name of the class
		 * @param repository the repository of the byte codes, by class name
		 * @param classLoader the class loader
		 * @return the class
		 * @throws ClassNotFoundException if the class, or a class that it needs, cannot be loaded nor defined
		 */
		public <T> Class<T> loadOrDefineByByteCode(
			String className,
			Map<String, ByteBuffer> repository,
			ClassLoader classLoader
		) throws ClassNotFoundException {
			if (!(classLoader instanceof MemoryClassLoader)) {
				return loadOrDefineByByteCode(
					className, clsName -> repository.get(clsName), classLoader,
					getDefineClassMethod(classLoader), getDefinePackageMethod(classLoader)
				);
			} else {
				for (Map.Entry<String, ByteBuffer> clazz : repository.entrySet()) {
					((MemoryClassLoader)classLoader).addByteCode(
						clazz.getKey(), clazz.getValue()
					);
				}
				return (Class<T>) classLoader.loadClass(className);
			}
		}


		private <T> Class<T> loadOrDefineByByteCode(
			String className,
			Function<String, ByteBuffer> byteCodeSupplier,
			ClassLoader classLoader,
			MethodHandle defineClassMethod,
			MethodHandle definePackageMethod
		) throws ClassNotFoundException {
			try {
				try {
					return (Class<T>) classLoader.loadClass(className);
				}  catch (ClassNotFoundException | NoClassDefFoundError exc) {
					Class<T> cls = defineOrLoad(classLoader, defineClassMethod, className, byteCodeSupplier.apply(className));
	    			definePackageFor(cls, classLoader, definePackageMethod);
	    			return cls;
				}
			}  catch (ClassNotFoundException | NoClassDefFoundError | InvocationTargetException exc) {
				if (byteCodeSupplier.apply(className) == null) {
					throw new ClassNotFoundException(className);
				}
				String newNotFoundClassName = Classes.retrieveNames(exc).stream().findFirst().orElseGet(() -> null);
				loadOrDefineByByteCode(
					newNotFoundClassName,
					byteCodeSupplier, classLoader, defineClassMethod, definePackageMethod
        		);
				return loadOrDefineByByteCode(className, byteCodeSupplier,
					classLoader,
					defineClassMethod, definePackageMethod
        		);
			}
	    }

		/**
		 * Loads the class with the name of a given class in a class loader or, if it cannot be loaded, defines it with
		 * the byte code of the given class, together with its package: the classes that it needs and that are not found
		 * are loaded or defined in the same way from the class loader of the given class.
		 *
		 * @param <T> the type of the class
		 * @param toLoad the class to load or define
		 * @param classLoader the class loader
		 * @return the class
		 * @throws ClassNotFoundException if the class cannot be loaded nor defined
		 */
		public <T> Class<T> loadOrDefine(
			Class<T> toLoad,
			ClassLoader classLoader
		) throws ClassNotFoundException {
			return loadOrDefine(
				toLoad, classLoader,
				getDefineClassMethod(classLoader),
				getDefinePackageMethod(classLoader)
			);
		}

		private <T> Class<T> loadOrDefine(
			Class<T> toLoad,
			ClassLoader classLoader,
			MethodHandle defineClassMethod,
			MethodHandle definePackageMethod
		) throws ClassNotFoundException {
			String className = toLoad.getName();
			try {
				try {
					return (Class<T>)classLoader.loadClass(className);
				} catch (ClassNotFoundException | NoClassDefFoundError exc) {
					Class<T> cls = defineOrLoad(classLoader, defineClassMethod, className, BufferHandler.shareContent(Classes.getByteCode(toLoad)));
	    			definePackageFor(cls, classLoader, definePackageMethod);
	    			return cls;
				}
			} catch (ClassNotFoundException | NoClassDefFoundError | InvocationTargetException exc) {
				String newNotFoundClassName = Classes.retrieveNames(exc).stream().findFirst().orElseGet(() -> null);
				loadOrDefine(
        			Driver.getClassByName(
        				newNotFoundClassName, false,
        				Classes.getClassLoader(toLoad), this.getClass()
        			),
        			classLoader, defineClassMethod, definePackageMethod
        		);
				return (Class<T>)loadOrDefine(
					Driver.getClassByName(
        				className, false, Classes.getClassLoader(toLoad), this.getClass()
        			),
        			classLoader, defineClassMethod, definePackageMethod
        		);
			}
	    }

		/**
		 * Defines the class described by a {@link JavaClass} in a class loader, together with its package, or loads it
		 * if it is already defined there.
		 *
		 * @param <T> the type of the class
		 * @param classLoader the class loader
		 * @param javaClass the class to define
		 * @return the class
		 * @throws ReflectiveOperationException if the class cannot be defined
		 */
		public <T> Class<T> defineOrLoad(ClassLoader classLoader, JavaClass javaClass) throws ReflectiveOperationException {
			String className = javaClass.getName();
			Class<T> definedClass = defineOrLoad(classLoader, getDefineClassMethod(classLoader), className, javaClass.getByteCode());
			definePackageFor(definedClass, classLoader, getDefinePackageMethod(classLoader));
			return definedClass;
		}


		private <T> Class<T> defineOrLoad(
			ClassLoader classLoader,
			MethodHandle method,
			String className,
			ByteBuffer byteCode
		) throws ClassNotFoundException, InvocationTargetException, NoClassDefFoundError {
			try {
				synchronized (getClassLoadingLock(classLoader, className)) {
					return (Class<T>)method.invokeWithArguments(classLoader, className, byteCode, null);
				}
			} catch (InvocationTargetException | ClassNotFoundException | NoClassDefFoundError exc) {
				throw exc;
			} catch (java.lang.LinkageError exc) {
				ManagedLoggerRepository.logWarn(getClass()::getName, "Class {} is already defined", className);
				return (Class<T>)classLoader.loadClass(className);
			} catch (Throwable exc) {
				if (byteCode == null) {
					throw new ClassNotFoundException(className);
				}
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		}

		private Package definePackage(
			ClassLoader classLoader, MethodHandle definePackageMethod,
			String name, String specTitle, String specVersion,
			String specVendor, String implTitle, String implVersion,
			String implVendor,
			URL sealBase
		) throws IllegalArgumentException {
			return Executor.get(() -> {
				try {
					return (Package) definePackageMethod.invokeWithArguments(
						classLoader, name, specTitle, specVersion, specVendor,
						implTitle, implVersion, implVendor, sealBase
					);
				} catch (IllegalArgumentException exc) {
					ManagedLoggerRepository.logWarn(getClass()::getName, "Package " + name + " already defined");
					return retrieveLoadedPackage(classLoader, name);
				}
			});
	    }

		private void definePackageFor(Class<?> cls,
			ClassLoader classLoader,
			MethodHandle definePackageMethod
		) {
			if (cls.getName().contains(".")) {
				String pckgName = cls.getName().substring(
			    	0, cls.getName().lastIndexOf(".")
			    );
			    if (retrieveLoadedPackage(classLoader, pckgName) == null) {
			    	Synchronizer.execute(classLoader + "_" + pckgName,() -> {
			    		if (retrieveLoadedPackage(classLoader, pckgName) == null) {
			    			definePackage(classLoader, definePackageMethod, pckgName, null, null, null, null, null, null, null);
			    		}
			    	});
			    }
			}
		}


		/**
		 * Returns a package defined in a class loader or in one of its parents.
		 *
		 * @param classLoader the class loader
		 * @param packageName the name of the package
		 * @return the package, or {@code null} if it is not defined
		 */
		public Package retrieveLoadedPackage(ClassLoader classLoader, String packageName) {
			Map<String, ?> packages = retrieveLoadedPackages(classLoader);
			Object packageToFind = packages.get(packageName);
			ClassLoader parentClassLoader = null;
			if (packageToFind != null) {
				if (packageToFind instanceof Package) {
					return (Package)packageToFind;
				} else {
					return Driver.getPackage(classLoader, packageName);
				}
			} else if ((parentClassLoader = getParent(classLoader)) != null) {
				return retrieveLoadedPackage(parentClassLoader, packageName);
			} else {
				return null;
			}
		}

		/**
		 * Returns the class loader, among a class loader and its parents, that loads a path, directly or through a
		 * folder or an archive that contains it: if more than one does, the farthest one is returned.
		 *
		 * @param classLoader the class loader
		 * @param path the path
		 * @return the class loader that loads the path, or {@code null} if none does
		 */
		public ClassLoader getClassLoaderOfPath(ClassLoader classLoader, String path) {
			FileSystemItem fIS = FileSystemItem.ofPath(path);
			ClassLoader pathLoader = null;
			for (ClassLoader cl : getHierarchy(classLoader)) {
				URL[] urls = getURLs(cl);
				if (urls != null) {
					for (URL url : urls) {
						FileSystemItem loadedPathFIS = FileSystemItem.of(url);
						if (loadedPathFIS.equals(fIS) || loadedPathFIS.isParentOf(fIS)) {
							pathLoader = cl;
						}
					}
				}
			}
			return pathLoader;
		}

		/**
		 * Tells whether class paths can be added to a class loader or to one of its parents: it is possible for a
		 * {@link URLClassLoader}, a builtin class loader and a {@link PathScannerClassLoader}.
		 *
		 * @param classLoader the class loader
		 * @return {@code true} if class paths can be added
		 */
		public boolean isItPossibleToAddClassPaths(ClassLoader classLoader) {
			if (classLoader != null) {
				if (classLoader instanceof URLClassLoader || Driver.isBuiltinClassLoader(classLoader) || classLoader instanceof PathScannerClassLoader) {
					return true;
				} else {
					return isItPossibleToAddClassPaths(getParent(classLoader));
				}
			} else {
				return false;
			}
		}

		/**
		 * Adds class paths to a class loader, as {@link #addClassPaths(ClassLoader, Predicate, Collection...)} does,
		 * scanning again all the paths if the class loader is a {@link PathScannerClassLoader}.
		 *
		 * @param classLoader the class loader
		 * @param classPaths the class paths
		 * @return the class paths added
		 */
		public Collection<String> addClassPath(ClassLoader classLoader, String... classPaths) {
			return addClassPaths(classLoader, Arrays.asList(classPaths));
		}

		/**
		 * Adds class paths to a class loader, as {@link #addClassPaths(ClassLoader, Predicate, Collection...)} does.
		 *
		 * @param classLoader the class loader
		 * @param checkForAddedClasses the predicate that selects the paths that a {@link PathScannerClassLoader} scans
		 * again
		 * @param classPaths the class paths
		 * @return the class paths added
		 */
		public Collection<String> addClassPath(ClassLoader classLoader, Predicate<String> checkForAddedClasses, String... classPaths) {
			return addClassPaths(classLoader, checkForAddedClasses, Arrays.asList(classPaths));
		}

		/**
		 * Adds class paths to a class loader or, if it does not support them, to the nearest of its parents that does.
		 * A {@link URLClassLoader} or a builtin class loader receives the URLs of the paths that it and its parents do
		 * not already load; a {@link PathScannerClassLoader} scans the paths, as
		 * {@link PathScannerClassLoader#scanPathsAndAddAllByteCodesFound(Collection, Predicate)} does.
		 *
		 * @param classLoader the class loader
		 * @param checkForAddedClasses the predicate that selects the paths that a {@link PathScannerClassLoader} scans
		 * again
		 * @param classPathCollections the class paths
		 * @return the class paths added
		 * @throws UnsupportedException if neither the class loader nor its parents support the adding of class paths
		 */
		public Collection<String> addClassPaths(ClassLoader classLoader, Predicate<String> checkForAddedClasses, Collection<String>... classPathCollections) {
			if (!(classLoader instanceof URLClassLoader || Driver.isBuiltinClassLoader(classLoader) || classLoader instanceof PathScannerClassLoader)) {
				if (!isItPossibleToAddClassPaths(classLoader)) {
					throw new UnsupportedException(
						Strings.compile("Could not add class paths to {} because the type {} is not supported",
								Objects.getId(classLoader), classLoader.getClass())
					);
				} else {
					return addClassPaths(getParent(classLoader), checkForAddedClasses, classPathCollections);
				}
			}
			if (Driver.isClassLoaderDelegate(classLoader)) {
				return addClassPaths(Fields.getDirect(classLoader, "classLoader"), checkForAddedClasses, classPathCollections);
			}
			Collection<String> paths = new HashSet<>();
			for (Collection<String> classPaths : classPathCollections) {
				paths.addAll(classPaths);
			}
			return Synchronizer.execute(Objects.getId(classLoader), () -> {
				if (classLoader instanceof URLClassLoader || Driver.isBuiltinClassLoader(classLoader)) {
					paths.removeAll(getAllLoadedPaths(classLoader));
					if (!paths.isEmpty()) {
						Object target = classLoader instanceof URLClassLoader ?
							classLoader :
							Fields.getDirect(classLoader, "ucp");
						if (target != null) {
							Consumer<URL> classPathAdder = 	urls -> Methods.invokeDirect(target, "addURL", urls);
							paths.stream().map(classPath -> FileSystemItem.ofPath(classPath).getURL()).forEach(url -> {
								classPathAdder.accept(url);
							});
							return paths;
						}
					}
				} else if (classLoader instanceof PathScannerClassLoader) {
					return ((PathScannerClassLoader)classLoader).scanPathsAndAddAllByteCodesFound(paths, checkForAddedClasses);
				}
				return new HashSet<>();
			});
		}

		/**
		 * Adds class paths to a class loader, as {@link #addClassPaths(ClassLoader, Predicate, Collection...)} does,
		 * scanning again all the paths if the class loader is a {@link PathScannerClassLoader}.
		 *
		 * @param classLoader the class loader
		 * @param classPathCollections the class paths
		 * @return the class paths added
		 */
		public Collection<String> addClassPaths(ClassLoader classLoader, Collection<String>... classPathCollections) {
			return addClassPaths(classLoader, (path) -> true, classPathCollections);
		}

		/**
		 * Returns the paths loaded by a class loader, without its parents: the paths scanned by a
		 * {@link PathScannerClassLoader}, or the paths of the {@linkplain #getURLs(ClassLoader) URLs} of the other
		 * class loaders.
		 *
		 * @param classLoader the class loader
		 * @return the paths loaded by the class loader
		 */
		public Collection<String> getLoadedPaths(ClassLoader classLoader) {
			Collection<String> paths = new LinkedHashSet<>();
			if (classLoader instanceof PathScannerClassLoader) {
				paths.addAll(((PathScannerClassLoader)classLoader).loadedPaths.entrySet()
					.stream().filter(entry -> entry.getValue()).map(entry -> entry.getKey()).collect(Collectors.toSet()));
			} else {
				URL[] resUrl = getURLs(classLoader);
				if (resUrl != null) {
					for (URL element : resUrl) {
						paths.add(Paths.convertURLPathToAbsolutePath(element.getPath()));
					}
				}
			}
			return paths;
		}

		/**
		 * Returns the paths loaded by a class loader and by its parents.
		 *
		 * @param classLoader the class loader
		 * @return the paths loaded
		 */
		public Collection<String> getAllLoadedPaths(ClassLoader classLoader) {
			Collection<String> paths = new LinkedHashSet<>();
			while(classLoader != null) {
				paths.addAll(getLoadedPaths(classLoader));
				classLoader = getParent(classLoader);
			}
			return paths;
		}


		/**
		 * Returns the URLs from which a class loader loads the classes: the URLs of a {@link URLClassLoader}, the URLs
		 * of the class path and of the modules in the file system of a builtin class loader, or the URLs of the paths
		 * scanned by a {@link PathScannerClassLoader}.
		 *
		 * @param classLoader the class loader
		 * @return the URLs, or {@code null} for the other kinds of class loaders
		 */
		public URL[] getURLs(ClassLoader classLoader) {
			if (classLoader instanceof URLClassLoader) {
				return ((URLClassLoader)classLoader).getURLs();
			} else if (Driver.isClassLoaderDelegate(classLoader)) {
				return getURLs(Fields.getDirect(classLoader, "classLoader"));
			} else if (Driver.isBuiltinClassLoader(classLoader)) {
				Object urlClassPath = Fields.getDirect(classLoader, "ucp");
				Collection<URL> urls = new ArrayList<>();
				if (urlClassPath != null) {
					urls.addAll(Arrays.asList(Methods.invoke(urlClassPath, "getURLs")));
				}
				Map<String, ?> nameToModule = Fields.getDirect(classLoader, "nameToModule");
				Map<?, ?> moduleToReader = Fields.getDirect(classLoader, "moduleToReader");
				if (nameToModule != null) {
					for (Object moduleReference : nameToModule.values() ) {
						URI uri = Fields.getDirect(moduleReference, "location");
						try {
							URL url = uri.toURL();
							if (url.toString().startsWith("file")) {
								Object moduleReader = moduleToReader.get(moduleReference);
								try {
									Collection<?> finders = Fields.getDirect(moduleReader, "finders");
									if (finders != null) {
										for (Object finder : finders) {
											Path path = Fields.getDirect(finder, "dir");
											if (path != null) {
												urls.add(path.toUri().toURL());
											}
										}
									}
								} catch (NoSuchFieldException exc) {

								}
								urls.add(url);

							}
						} catch (MalformedURLException exc) {
							org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
						}
					}
				}
				return urls.toArray(new URL[urls.size()]);
			} else if (classLoader instanceof PathScannerClassLoader) {
				return ((PathScannerClassLoader)classLoader).getURLs();
			}
			return null;
		}


		/**
		 * Removes a class loader from the cache of the maps of the packages.
		 *
		 * @param classLoader the class loader
		 */
		public void unregister(ClassLoader classLoader) {
			classLoadersPackages.remove(classLoader);
		}

		/**
		 * Releases the caches of the component. The component supplied by
		 * {@link org.burningwave.core.assembler.StaticComponentContainer#ClassLoaders} cannot be closed: in that case
		 * it throws an {@link Exception}, even though it does not declare it.
		 */
		@Override
		public void close() {
			if (this != StaticComponentContainer.ClassLoaders) {
				this.classLoadersMethods.clear();
				this.classLoadersMethods = null;
				this.classLoadersPackages.clear();
				this.classLoadersPackages = null;
				this.builtinClassLoaderClassParentField = null;
			} else {
				org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Could not close singleton instance {}", this);
			}
		}

		/**
		 * Thrown when a class loader does not support an operation, such as the adding of class paths.
		 */
		public static class UnsupportedException extends RuntimeException {

			private static final long serialVersionUID = 8964839983768809586L;

			/**
			 * Creates the exception with a message.
			 *
			 * @param s the message
			 */
			public UnsupportedException(String s) {
				super(s);
			}

			/**
			 * Creates the exception with a message and a cause.
			 *
			 * @param s the message
			 * @param cause the cause
			 */
			public UnsupportedException(String s, Throwable cause) {
				super(s, cause);
			}
		}

		/**
		 * A listener notified when the component changes the parent of a class loader.
		 */
		public static interface NotificationListenerOfParentsChange {

			/**
			 * Receives the notification of a change of the parent of a class loader.
			 *
			 * @param context the description of the change
			 */
			public void receive(ChangeParentsContext context);

		}

		/**
		 * The description of a change of the parent of a class loader.
		 */
		public static class ChangeParentsContext extends org.burningwave.core.Context {

			private enum Elements {
				TARGET,
				NEW_PARENT,
				OLD_PARENT
			}

			private ChangeParentsContext(ClassLoader target, ClassLoader newParent, ClassLoader oldParent) {
				put(Elements.TARGET, target);
				put(Elements.NEW_PARENT, newParent);
				put(Elements.OLD_PARENT, oldParent);
			}

			/**
			 * Returns the class loader whose parent has changed.
			 *
			 * @param <C> the type of the class loader
			 * @return the class loader whose parent has changed
			 */
			public <C extends ClassLoader> C getTarget() {
				return get(Elements.TARGET);
			}

			/**
			 * Returns the new parent.
			 *
			 * @param <C> the type of the class loader
			 * @return the new parent
			 */
			public <C extends ClassLoader> C getNewParent() {
				return get(Elements.NEW_PARENT);
			}

			/**
			 * Returns the previous parent.
			 *
			 * @param <C> the type of the class loader
			 * @return the previous parent
			 */
			public <C extends ClassLoader> C getOldParent() {
				return get(Elements.OLD_PARENT);
			}
		}

	}

}
