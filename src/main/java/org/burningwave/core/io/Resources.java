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
package org.burningwave.core.io;


import static org.burningwave.core.assembler.StaticComponentContainer.ClassLoaders;
import static org.burningwave.core.assembler.StaticComponentContainer.Classes;
import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Paths;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.stream.Collectors;


/**
 * Retrieves the resources of class loaders, as URLs, streams, text or {@link FileSystemItem} objects, and the manifests
 * of the libraries. The resources are found through the JVM driver, also in the parents of a class loader when
 * requested. The component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#Resources}.
 */
public class Resources {
	private final static Map.Entry<URL, InputStream> EMPTY_RESOURCE;

	static {
		EMPTY_RESOURCE = new AbstractMap.SimpleImmutableEntry<>(null, null);
	}

	/**
	 * Returns the URLs of all the resources with a relative path found by a class loader and by its parents, or only by
	 * its parents.
	 *
	 * @param resourceRelativePath the relative path of the resources, such as {@code META-INF/MANIFEST.MF}
	 * @param resourceClassLoader the class loader
	 * @param onlyParents {@code true} to search only in the parents of the class loader
	 * @return the URLs of the resources found
	 */
	public  Collection<URL> getAll(String resourceRelativePath, ClassLoader resourceClassLoader, boolean onlyParents) {
		return Driver.getResources(
			resourceRelativePath,
			false,
			onlyParents ?
				ClassLoaders.getAllParents(resourceClassLoader) :
				ClassLoaders.getHierarchy(resourceClassLoader)
		);
	}

	/**
	 * Returns the URLs of all the resources with a relative path found by some class loaders.
	 *
	 * @param resourceRelativePath the relative path of the resources
	 * @param resourceClassLoaders the class loaders
	 * @return the URLs of the resources found
	 */
	public Collection<URL> getAll(String resourceRelativePath, ClassLoader... resourceClassLoaders) {
		return Driver.getResources(resourceRelativePath, false, resourceClassLoaders);
	}

	/**
	 * Returns the URL of the first resource with a relative path found by a class loader and by its parents, or only by
	 * its parents.
	 *
	 * @param resourceRelativePath the relative path of the resource
	 * @param resourceClassLoader the class loader
	 * @param onlyParents {@code true} to search only in the parents of the class loader
	 * @return the URL of the resource, or {@code null} if it is not found
	 */
	public URL get(String resourceRelativePath, ClassLoader resourceClassLoader, boolean onlyParents) {
		Collection<URL> resourceURLs = Driver.getResources(resourceRelativePath, true, onlyParents ?
			ClassLoaders.getAllParents(resourceClassLoader) :
			ClassLoaders.getHierarchy(resourceClassLoader)
		);
		if (!resourceURLs.isEmpty()) {
			return  resourceURLs.iterator().next();
		}
		return null;
	}

	/**
	 * Returns the URL of the first resource with a relative path found by some class loaders.
	 *
	 * @param resourceRelativePath the relative path of the resource
	 * @param resourceClassLoaders the class loaders
	 * @return the URL of the resource, or {@code null} if it is not found
	 */
	public URL get(String resourceRelativePath, ClassLoader... resourceClassLoaders) {
		Collection<URL> resourceURLs = Driver.getResources(resourceRelativePath, true, resourceClassLoaders);
		if (!resourceURLs.isEmpty()) {
			return  resourceURLs.iterator().next();
		}
		return null;
	}

	/**
	 * Returns the URL of the first resource with a relative path found by some class loaders.
	 *
	 * @param resourceRelativePath the relative path of the resource
	 * @param resourceClassLoaders the class loaders
	 * @return the URL of the resource, or {@code null} if it is not found
	 */
	public URL get(String resourceRelativePath, Collection<ClassLoader> resourceClassLoaders) {
		Collection<URL> resourceURLs = Driver.getResources(resourceRelativePath, true, resourceClassLoaders);
		if (!resourceURLs.isEmpty()) {
			return  resourceURLs.iterator().next();
		}
		return null;
	}

	/**
	 * Opens the input streams of all the resources with a relative path found by a class loader and by its parents, or
	 * only by its parents: the caller must close them.
	 *
	 * @param resourceRelativePath the relative path of the resources
	 * @param resourceClassLoader the class loader
	 * @param onlyParents {@code true} to search only in the parents of the class loader
	 * @return the input streams, mapped by the URL of the resource
	 */
	public Map<URL, InputStream> getAsInputStreams(String resourceRelativePath, ClassLoader resourceClassLoader, boolean onlyParents) {
		return getAsInputStreams(
			resourceRelativePath, () ->
			Driver.getResources(
				resourceRelativePath,
				false,
				onlyParents ?
					ClassLoaders.getAllParents(resourceClassLoader) :
					ClassLoaders.getHierarchy(resourceClassLoader)
			)
		);
	}

	/**
	 * Opens the input streams of all the resources with a relative path found by some class loaders: the caller must
	 * close them.
	 *
	 * @param resourceRelativePath the relative path of the resources
	 * @param resourceClassLoaders the class loaders
	 * @return the input streams, mapped by the URL of the resource
	 */
	public Map<URL, InputStream> getAsInputStreams(String resourceRelativePath, ClassLoader... resourceClassLoaders) {
		return getAsInputStreams(
			resourceRelativePath,
			() -> Driver.getResources(resourceRelativePath, false, resourceClassLoaders)
		);
	}

	private Map<URL, InputStream> getAsInputStreams(String resourceRelativePath, Supplier<Collection<URL>> resourceSupplier) {
		Map<URL, InputStream> streams = new LinkedHashMap<>();
		for (URL resourceURL : resourceSupplier.get() ) {
			try {
				streams.put(
					resourceURL,
					resourceURL.openStream()
				);
			} catch (Throwable exc) {
				try {
					streams.put(
						resourceURL,
						FileSystemItem.of(resourceURL).toInputStream()
					);
				} catch (Throwable exc2) {
					return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
				}
			}
		}
		return streams;
	}

	/**
	 * Opens the input stream of the first resource with a relative path found by a class loader and by its parents, or
	 * only by its parents: the caller must close it.
	 *
	 * @param resourceRelativePath the relative path of the resource
	 * @param resourceClassLoader the class loader
	 * @param onlyParents {@code true} to search only in the parents of the class loader
	 * @return the URL and the input stream of the resource, both {@code null} if the resource is not found
	 */
	public Map.Entry<URL, InputStream> getAsInputStream(String resourceRelativePath, ClassLoader resourceClassLoader, boolean onlyParents) {
		return getAsInputStream(
			resourceRelativePath,() ->
			Driver.getResources(resourceRelativePath, true, onlyParents ?
				ClassLoaders.getAllParents(resourceClassLoader) :
				ClassLoaders.getHierarchy(resourceClassLoader)
			)
		);
	}

	/**
	 * Opens the input stream of the first resource with a relative path found by some class loaders: the caller must
	 * close it.
	 *
	 * @param resourceRelativePath the relative path of the resource
	 * @param resourceClassLoaders the class loaders
	 * @return the URL and the input stream of the resource, both {@code null} if the resource is not found
	 */
	public Map.Entry<URL, InputStream> getAsInputStream(String resourceRelativePath, ClassLoader... resourceClassLoaders) {
		return getAsInputStream(
			resourceRelativePath, () ->
				Driver.getResources(resourceRelativePath, true, resourceClassLoaders)
		);
	}

	private Map.Entry<URL, InputStream> getAsInputStream(String resourceRelativePath, Supplier<Collection<URL>> resourceSupplier) {
		Collection<URL> resourceURLs = resourceSupplier.get();
		if (!resourceURLs.isEmpty()) {
			URL resourceURL = resourceURLs.iterator().next();
			try {
				return new AbstractMap.SimpleImmutableEntry<>(
					resourceURL,
					resourceURL.openStream()
				);
			} catch (Throwable exc) {
				try {
					return new AbstractMap.SimpleImmutableEntry<>(
						resourceURL,
						FileSystemItem.of(resourceURL).toInputStream()
					);
				} catch (Throwable exc2) {
					return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
				}
			}
		}
		return EMPTY_RESOURCE;
	}


	/**
	 * Returns the class file of a class, found through its class loader.
	 *
	 * @param cls the class
	 * @return the class file
	 */
	public FileSystemItem get(Class<?> cls) {
		return FileSystemItem.of(get(Classes.toPath(cls), Classes.getClassLoader(cls)));
	}

	/**
	 * Returns the class path, a folder or an archive, that contains the class file of a class.
	 *
	 * @param cls the class
	 * @return the class path
	 */
	public FileSystemItem getClassPath(Class<?> cls) {
		String classRelativePath = Classes.toPath(cls);
		String classAbsolutePath = FileSystemItem.of(get(classRelativePath, Classes.getClassLoader(cls))).getAbsolutePath();
		return FileSystemItem.ofPath(classAbsolutePath.substring(0, classAbsolutePath.lastIndexOf(classRelativePath) - 1) );
	}


	/**
	 * Returns the content, as text, of the first resource with a relative path found by a class loader and by its
	 * parents, or only by its parents.
	 *
	 * @param resourceRelativePath the relative path of the resource
	 * @param resourceClassLoader the class loader
	 * @param onlyParents {@code true} to search only in the parents of the class loader
	 * @return the content of the resource
	 * @throws IOException if the resource cannot be read
	 */
	public StringBuffer getAsStringBuffer(String resourceRelativePath, ClassLoader resourceClassLoader, boolean onlyParents) throws IOException {
		try (InputStream inputSteram = getAsInputStream(resourceRelativePath, resourceClassLoader, onlyParents).getValue()) {
			return getAsStringBuffer(inputSteram);
		}
	}


	/**
	 * Reads an input stream as text and then closes it.
	 *
	 * @param inputStream the input stream
	 * @return the text read, with a line feed after each line
	 * @throws IOException if the stream cannot be read
	 */
	public StringBuffer getAsStringBuffer(InputStream inputStream) throws IOException {
		try (BufferedReader reader = new BufferedReader(
				new InputStreamReader(
					inputStream
				)
			)
		) {
			StringBuffer result = new StringBuffer();
			String sCurrentLine;
			while ((sCurrentLine = reader.readLine()) != null) {
				result.append(sCurrentLine + "\n");
			}
			return result;
		}
	}

	/**
	 * Returns all the resources with some relative paths found by a class loader and by its parents, such as the
	 * folders of a package in every class path.
	 *
	 * @param classLoader the class loader
	 * @param paths the relative paths of the resources, such as {@code org/example}
	 * @return the resources found
	 */
	@SafeVarargs
	public final Collection<FileSystemItem> getAsFileSystemItems(ClassLoader classLoader, String... paths) {
		return getAsFileSystemItems(classLoader, Arrays.asList(paths));
	}

	/**
	 * Returns all the resources with the relative paths in the collections found by a class loader and by its parents.
	 *
	 * @param classLoader the class loader
	 * @param pathCollections the collections of relative paths of the resources
	 * @return the resources found
	 */
	@SafeVarargs
	public final Collection<FileSystemItem> getAsFileSystemItems(ClassLoader classLoader, Collection<String>... pathCollections) {
		Collection<FileSystemItem> paths = new HashSet<>();
		for (Collection<String> pathCollection : pathCollections) {
			for (String path : pathCollection) {
				paths.addAll(
					getAll(path, classLoader, false).stream().map(url ->
						FileSystemItem.of(url)
					).collect(Collectors.toSet())
				);
			}
		}
		return paths;
	}

	/**
	 * Returns the manifests, found by some class loaders, whose main attributes match a predicate: the manifests that
	 * cannot be read are logged and skipped.
	 *
	 * @param attributesPredicate the predicate, which receives the main attributes of a manifest
	 * @param resourceClassLoaders the class loaders
	 * @return the manifests found
	 */
	public final Collection<Manifest> getManifestByMainAttributes(Predicate<Attributes> attributesPredicate, ClassLoader... resourceClassLoaders) {
		Map<URL, InputStream> manifestISs = getAsInputStreams("META-INF/MANIFEST.MF", resourceClassLoaders);
		Collection<Manifest> manifests = new ArrayList<>();
		for (Map.Entry<URL, InputStream> entry : manifestISs.entrySet()) {
			try (InputStream iS = entry.getValue()) {
				try {
					Manifest manifest = new Manifest(iS);
					Attributes attr = manifest.getMainAttributes();
			        if (attributesPredicate.test(attr)) {
			        	manifests.add(manifest);
			        }
				} catch (Throwable exc){
					ManagedLoggerRepository.logError(Resources.class::getName, "Unable to read manifest file '{}'", Paths.convertURLPathToAbsolutePath(entry.getKey().getPath()));
				}
			} catch (Throwable exc) {
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
			}
		}
		manifestISs.clear();
		return manifests;
	}

	/**
	 * Returns, as maps, the main attributes of the manifests that match a predicate. The class loaders are currently
	 * not passed on: the manifests are searched as {@link #getManifestByMainAttributes(Predicate, ClassLoader...)} does
	 * without class loaders.
	 *
	 * @param attributesPredicate the predicate, which receives the main attributes of a manifest
	 * @param resourceClassLoaders not used
	 * @return the main attributes of the manifests found
	 */
	public final Collection<Map<String, String>> getManifestAsMapByMainAttributes(Predicate<Attributes> attributesPredicate, ClassLoader... resourceClassLoaders) {
		Collection<Manifest> manifests = getManifestByMainAttributes(attributesPredicate);
		Collection<Map<String, String>> manifestMaps = new ArrayList<>();
		for (Manifest manifest : manifests) {
			Map<String, String> manifestMap = (manifest.getMainAttributes().entrySet().stream().collect(
				Collectors.toMap(
					entry-> entry.getKey().toString(),
					entry-> entry.getValue().toString())
				)
			);
			manifestMaps.add(manifestMap);
		}
		return manifestMaps;
	}

}
