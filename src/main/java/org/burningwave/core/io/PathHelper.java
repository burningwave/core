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

import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;

import java.io.InputStream;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Predicate;


/**
 * Manages the groups of paths of the configuration and finds resources in them. A group is a property whose key starts
 * with {@code paths.}: its value contains paths separated by semicolons, which can include other groups and system
 * properties through placeholders, such as {@code ${paths.main-class-paths}} or
 * {@code ${system.properties:java.class.path}}. A path in the form {@code //folder//children:regex}, or
 * {@code //folder//allChildren:regex}, stands for the direct, or nested, children of the folder whose absolute path
 * matches the regular expression. Only the paths that exist are kept:
 * <pre>{@code
 * paths.my-libraries=\
 *     ${paths.main-class-paths};\
 *     //${system.properties:user.home}/libs//children:.*?\.jar;
 * }</pre>
 * The path helper is supplied by {@link org.burningwave.core.assembler.ComponentSupplier#getPathHelper()}.
 */
public interface PathHelper {

	/**
	 * The configuration of the path helper.
	 */
	public static abstract class Configuration {

		/**
		 * The prefix of the groups of paths and the keys of the main groups.
		 */
		public static abstract class Key {
			/**
			 * The prefix of the keys of the groups of paths.
			 */
			public static String PATHS_PREFIX = "paths.";
			/**
			 * The key of the group of the main class paths: by default the class path of the JVM, that is the value of
			 * the {@code java.class.path} system property.
			 */
			public static String MAIN_CLASS_PATHS = PATHS_PREFIX + "main-class-paths";
			/**
			 * The placeholder of the {@link #MAIN_CLASS_PATHS} group.
			 */
			public static String MAIN_CLASS_PATHS_PLACE_HOLDER = "${" + MAIN_CLASS_PATHS + "}";
			/**
			 * The key of the group that extends the main class paths: by default the jar files in the {@code lib} and
			 * {@code lib/ext} folders of the Java home and in the {@code lib} folder of its parent.
			 */
			public static String MAIN_CLASS_PATHS_EXTENSION = MAIN_CLASS_PATHS + ".extension";
			/**
			 * The key of the group of the main class repositories: by default the jmod files of the JDK.
			 */
			public static String MAIN_CLASS_REPOSITORIES = PATHS_PREFIX + "main-class-repositories";
		}

		/**
		 * The default values of the configuration properties of the path helper.
		 */
		public final static Map<String, Object> DEFAULT_VALUES;

		static {
			Map<String, Object> defaultValues = new HashMap<>();

			defaultValues.put(Key.MAIN_CLASS_PATHS, "${system.properties:java.class.path}");
			defaultValues.put(
				Key.MAIN_CLASS_PATHS_EXTENSION,
				"//${system.properties:java.home}/lib//children:.*?\\.jar" + IterableObjectHelper.getDefaultValuesSeparator() +
				"//${system.properties:java.home}/lib/ext//children:.*?\\.jar" + IterableObjectHelper.getDefaultValuesSeparator() +
				"//${system.properties:java.home}/../lib//children:.*?\\.jar" + IterableObjectHelper.getDefaultValuesSeparator()
			);
			defaultValues.put(
				Key.MAIN_CLASS_REPOSITORIES,
				"//${system.properties:java.home}/jmods//children:.*?\\.jmod" + IterableObjectHelper.getDefaultValuesSeparator()
			);

			DEFAULT_VALUES = Collections.unmodifiableMap(defaultValues);
		}

	}

	/**
	 * Creates a path helper. Usually it is not called directly: it is supplied by
	 * {@link org.burningwave.core.assembler.ComponentSupplier#getPathHelper()}.
	 *
	 * @param config the configuration, which contains the groups of paths
	 * @return the new path helper
	 */
	public static PathHelper create(Map<?, ?> config) {
		return new PathHelperImpl(config);
	}

	/**
	 * Returns the class path, a jar file or a folder, that contains Burningwave Core.
	 *
	 * @return the absolute path of the class path
	 */
	String getBurningwaveRuntimeClassPath();

	/**
	 * Returns the paths of the {@link Configuration.Key#MAIN_CLASS_PATHS} group.
	 *
	 * @return the main class paths
	 */
	public Collection<String> getMainClassPaths();

	/**
	 * Returns the paths of the {@link Configuration.Key#MAIN_CLASS_PATHS} and
	 * {@link Configuration.Key#MAIN_CLASS_PATHS_EXTENSION} groups.
	 *
	 * @return the main class paths and their extension
	 */
	public Collection<String> getAllMainClassPaths();

	/**
	 * Returns the paths of all the groups loaded so far.
	 *
	 * @return the paths
	 */
	public Collection<String> getAllPaths();

	/**
	 * Returns the paths of some groups, loading them from the configuration the first time.
	 *
	 * @param names the names of the groups, with or without the {@code paths.} prefix
	 * @return the paths of the groups
	 */
	public Collection<String> getPaths(String... names);

	/**
	 * Adds paths to a group, appending them to its property, and loads the group again.
	 *
	 * @param pathGroupName the name of the group, with or without the {@code paths.} prefix
	 * @param paths the paths to add, separated by semicolons, or {@code null} to only load the group
	 * @return the paths of the group
	 */
	public Collection<String> loadAndMapPaths(String pathGroupName, String paths);

	/**
	 * Returns the nested children of all the paths whose absolute path matches a predicate.
	 *
	 * @param absolutePathPredicate the predicate, which receives the absolute path of a resource
	 * @return the resources found
	 */
	public Collection<FileSystemItem> findResources(Predicate<String> absolutePathPredicate);

	/**
	 * Returns the absolute paths of the nested children of all the paths that match a predicate.
	 *
	 * @param absolutePathPredicate the predicate, which receives the absolute path of a resource
	 * @return the absolute paths of the resources found
	 */
	public Collection<String> getAbsolutePathsOfResources(Predicate<String> absolutePathPredicate);

	/**
	 * Returns the absolute path of the resource with a path relative to the paths: see {@link #getResource(String)}.
	 *
	 * @param resourceRelativePath the relative path, such as {@code org/example/config.properties}
	 * @return the absolute path, or {@code null} if the resource is not found
	 */
	public String getAbsolutePathOfResource(String resourceRelativePath);

	/**
	 * Returns the absolute paths of all the resources found with some paths relative to the paths.
	 *
	 * @param resourceRelativePath the relative paths
	 * @return the absolute paths of the resources found
	 */
	public Collection<String> getAbsolutePathsOfResource(String... resourceRelativePath);

	/**
	 * Returns all the resources found with some paths relative to the paths: a relative path can match a resource in
	 * more than one path.
	 *
	 * @param resourcesRelativePaths the relative paths
	 * @return the resources found
	 */
	public Collection<FileSystemItem> getResources(String... resourcesRelativePaths);

	/**
	 * Returns the resource with a path relative to the paths. If resources with different absolute paths are found,
	 * this method throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param resourceRelativePath the relative path, such as {@code org/example/config.properties}
	 * @return the resource, or {@code null} if it is not found
	 */
	public FileSystemItem getResource(String resourceRelativePath);

	/**
	 * Collects, through a consumer, the resources found with some paths relative to the paths.
	 *
	 * @param <T> the type of the objects collected
	 * @param fileConsumer the consumer, which receives the collection and a resource found, and adds to the collection
	 * what it needs
	 * @param resourcesRelativePaths the relative paths
	 * @return the objects collected
	 */
	public <T> Collection<T> getResources(BiConsumer<Collection<T>, FileSystemItem> fileConsumer, String... resourcesRelativePaths);

	/**
	 * Returns the object that a consumer collects for the resource with a path relative to the paths: see
	 * {@link #getResource(String)}.
	 *
	 * @param <T> the type of the object
	 * @param fileConsumer the consumer, which receives the collection and the resource found, and adds to the
	 * collection what it needs
	 * @param resourceRelativePath the relative path
	 * @return the object collected, or {@code null} if the resource is not found
	 */
	public <T> T getResource(BiConsumer<Collection<T>, FileSystemItem> fileConsumer, String resourceRelativePath);

	/**
	 * Returns the input streams of all the resources found with some paths relative to the paths.
	 *
	 * @param resourcesRelativePaths the relative paths
	 * @return the input streams
	 */
	public Collection<InputStream> getResourcesAsStreams(String... resourcesRelativePaths);

	/**
	 * Returns the input stream of the resource with a path relative to the paths: see {@link #getResource(String)}.
	 *
	 * @param resourceRelativePath the relative path
	 * @return the input stream, or {@code null} if the resource is not found
	 */
	public InputStream getResourceAsStream(String resourceRelativePath);

	/**
	 * Returns the content, as text, of the resource with a path relative to the paths: see
	 * {@link #getResource(String)}.
	 *
	 * @param resourceRelativePath the relative path
	 * @return the content of the resource
	 */
	public StringBuffer getResourceAsStringBuffer(String resourceRelativePath);

	/**
	 * Returns the paths that are not contained in other paths of the same set.
	 *
	 * @param paths the absolute paths
	 * @return the paths that remain
	 */
	public Collection<String> optimize(String... paths);

	/**
	 * Returns the paths that are not contained in other paths of the collection, which is not modified.
	 *
	 * @param paths the absolute paths
	 * @return the paths that remain
	 */
	public Collection<String> optimize(Collection<String> paths);

	/**
	 * Returns the items that are not contained in other items of the same set.
	 *
	 * @param paths the items
	 * @return the items that remain
	 */
	public Collection<FileSystemItem> optimizeFileSystemItems(FileSystemItem... paths);

	/**
	 * Removes from a collection the items contained in other items of the same collection.
	 *
	 * @param paths the collection, which is modified
	 * @return the collection passed
	 */
	public Collection<FileSystemItem> optimizeFileSystemItems(Collection<FileSystemItem> paths);

	/**
	 * Returns the paths of all the groups loaded so far that match a predicate.
	 *
	 * @param pathPredicate the predicate, which receives an absolute path
	 * @return the paths that match
	 */
	public Collection<String> getPaths(Predicate<String> pathPredicate);

	/**
	 * Returns the only path of the groups loaded so far that matches a predicate. If more than one path matches, this
	 * method throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param pathPredicate the predicate, which receives an absolute path
	 * @return the path, or {@code null} if no path matches
	 */
	public String getPath(Predicate<String> pathPredicate);

}
