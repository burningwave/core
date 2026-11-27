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


import static org.burningwave.core.assembler.StaticComponentContainer.BufferHandler;
import static org.burningwave.core.assembler.StaticComponentContainer.Cache;
import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Objects;
import static org.burningwave.core.assembler.StaticComponentContainer.Paths;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.burningwave.core.classes.JavaClass;
import org.burningwave.core.function.Executor;
import org.burningwave.core.iterable.IterableObjectHelper.IterationConfig;

/**
 * A file, a folder, an archive or an entry of an archive, with the same API: the supported archives are the zip, jar,
 * war, ear and jmod files, also nested in other archives. The path of an entry continues the path of its archive, as in
 * {@code C:/libs/app.ear/lib/service.jar/org/example/Service.class}.
 * <p>
 * There is a single instance for each absolute path, and the instances are cached together with their children and
 * their content: {@link #refresh()} reloads them from the file system. For example:
 * <pre>{@code
 * FileSystemItem folder = FileSystemItem.ofPath("C:/libs");
 * for (FileSystemItem child : folder.findInAllChildren(
 *     FileSystemItem.Criteria.forAllFileThat(item -> "class".equals(item.getExtension()))
 * )) {
 *     ByteBuffer byteCode = child.toByteBuffer();
 * }
 * }</pre>
 */
@SuppressWarnings("resource")
public class FileSystemItem implements Comparable<FileSystemItem> {

	private final static Function<String, Boolean> isContainer = conventionedAbsolutePath ->
		conventionedAbsolutePath.endsWith("/");

	private final static Function<String, Boolean> isFolder = conventionedAbsolutePath ->
		conventionedAbsolutePath.endsWith("/") && !conventionedAbsolutePath.endsWith(IterableZipContainer.PATH_SUFFIX);

	private final static Function<String, Boolean> isCompressed = conventionedAbsolutePath ->
		(conventionedAbsolutePath.contains(IterableZipContainer.PATH_SUFFIX)
			&& !conventionedAbsolutePath.endsWith(IterableZipContainer.PATH_SUFFIX))
			|| (conventionedAbsolutePath.contains(IterableZipContainer.PATH_SUFFIX)
					&& conventionedAbsolutePath.endsWith(IterableZipContainer.PATH_SUFFIX)
					&& conventionedAbsolutePath
							.indexOf(IterableZipContainer.PATH_SUFFIX) != conventionedAbsolutePath
									.lastIndexOf(IterableZipContainer.PATH_SUFFIX));

	private final static Function<String, Boolean> isArchive = conventionedAbsolutePath ->
		conventionedAbsolutePath.endsWith(IterableZipContainer.PATH_SUFFIX);

	private final static String instanceIdPrefix;
	private final static Supplier<Collection<FileSystemItem>> newCollectionSupplier;

	private Map.Entry<String, String> absolutePath;
	private FileSystemItem parent;
	private FileSystemItem parentContainer;
	private Collection<FileSystemItem> children;
	private Collection<FileSystemItem> allChildren;
	private String instanceId;
	private AtomicReference<JavaClass> javaClassWrapper;

	static {
		instanceIdPrefix = FileSystemItem.class.getName();
		newCollectionSupplier = ArrayList::new;
	}

	/**
	 * Returns the item of a file or of a folder.
	 *
	 * @param file the file or the folder
	 * @return the item
	 */
	public static FileSystemItem of(File file) {
		return ofPath(file.getAbsolutePath());
	}

	/**
	 * Returns the item of a URL, such as a {@code file:} or a {@code jar:} URL.
	 *
	 * @param realAbsolutePath the URL
	 * @return the item
	 */
	public static FileSystemItem of(URL realAbsolutePath) {
		return ofPath(Paths.convertURLPathToAbsolutePath(realAbsolutePath.getPath()));
	}

	/**
	 * Returns the item of an absolute path, which can continue inside archives. The path is normalized; the item is
	 * created the first time and then taken from the cache, even if the path does not exist: see {@link #exists()}.
	 *
	 * @param realAbsolutePath the absolute path
	 * @return the item
	 */
	public static FileSystemItem ofPath(String realAbsolutePath) {
		return ofPath(realAbsolutePath, null);
	}

	static FileSystemItem ofPath(String realAbsolutePath, String conventionedAbsolutePath) {
		final String realAbsolutePathCleaned = Paths.toNormalizedCleanedAbsolutePath(realAbsolutePath);
		FileSystemItem fileSystemItem = Cache.pathForFileSystemItems.getOrUploadIfAbsent(realAbsolutePathCleaned,
				() -> {
					if (Strings.isNotEmpty(realAbsolutePathCleaned)) {
						return new FileSystemItem(realAbsolutePathCleaned, conventionedAbsolutePath);
					}
					return null;
				});
		if (fileSystemItem.absolutePath.getValue() == null && conventionedAbsolutePath != null) {
			fileSystemItem.absolutePath.setValue(conventionedAbsolutePath);
		}
		return fileSystemItem;
	}

	private FileSystemItem(String realAbsolutePath, String conventionedAbsolutePath) {
		realAbsolutePath = Paths.clean(realAbsolutePath);
		this.absolutePath = new AbstractMap.SimpleEntry<>(realAbsolutePath, conventionedAbsolutePath);
		instanceId = instanceIdPrefix + "_" + System.currentTimeMillis() + "_" + realAbsolutePath;
	}

	private String computeConventionedAbsolutePath() {
		String conventionedAbsolutePath = absolutePath.getValue();
		FileSystemItem parentContainer = this.parentContainer;
		String absolutePath = this.absolutePath.getKey();
		if ((conventionedAbsolutePath == null) || parentContainer == null) {
			conventionedAbsolutePath = Synchronizer.execute(absolutePath, () -> {
				FileSystemItem parentContainerTemp = this.parentContainer;
				String conventionedAbsolutePathTemp = this.absolutePath.getValue();
				if (conventionedAbsolutePathTemp == null || parentContainerTemp == null) {
					if (parentContainerTemp != null && parentContainerTemp.isArchive()) {
						ByteBuffer parentContainerContent = parentContainerTemp.toByteBuffer();
						String relativePath = absolutePath.replace(parentContainerTemp.getAbsolutePath() + "/", "");
						conventionedAbsolutePathTemp = parentContainerTemp.computeConventionedAbsolutePath()
								+ retrieveConventionedRelativePath(parentContainerContent,
										parentContainerTemp.getAbsolutePath(), relativePath);
						this.absolutePath.setValue(conventionedAbsolutePathTemp);
					} else {
						conventionedAbsolutePathTemp = retrieveConventionedAbsolutePath(absolutePath, "");
						this.absolutePath.setValue(conventionedAbsolutePathTemp);
					}
				}
				return conventionedAbsolutePathTemp;
			});
		}
		if (conventionedAbsolutePath == null) {
			destroy();
		}
		return conventionedAbsolutePath;
	}

	/**
	 * Copies all the nested children of this folder or archive into a folder, keeping their relative paths: the
	 * archives are not copied as files, but their entries are.
	 *
	 * @param folder the absolute path of the destination folder
	 * @return the destination folder
	 */
	public FileSystemItem copyAllChildrenTo(String folder) {
		return copyAllChildrenTo(folder, null);
	}

	/**
	 * Copies the nested children of this folder or archive that pass a filter into a folder, keeping their relative
	 * paths: the archives are not copied as files, but their entries are.
	 *
	 * @param folder the absolute path of the destination folder
	 * @param filter the filter of the children, or {@code null} for all of them
	 * @return the destination folder
	 */
	public FileSystemItem copyAllChildrenTo(String folder, FileSystemItem.Criteria filter) {
		FileSystemItem.Criteria finalFilter = FileSystemItem.Criteria
				.forAllFileThat(fileSystemItem -> !fileSystemItem.isArchive());
		finalFilter = filter != null ? finalFilter.and(filter) : finalFilter;
		Collection<FileSystemItem> allChildren = findInAllChildren(finalFilter);
		for (FileSystemItem child : allChildren) {
			FileSystemItem destFile = FileSystemItem
					.ofPath(folder + child.getAbsolutePath().replaceFirst(this.getAbsolutePath(), ""));
			if (child.isFolder()) {
				File file = new File(destFile.getAbsolutePath());
				if (!file.exists()) {
					file.mkdirs();
				}
			} else {
				Streams.store(destFile.getParent().getAbsolutePath() + "/" + child.getName(), child.toByteBuffer());
			}
		}
		return FileSystemItem.ofPath(folder).refresh();
	}

	/**
	 * Copies this item into a folder: a folder or an archive becomes a folder with the same name, which contains the
	 * copies of its children.
	 *
	 * @param folder the absolute path of the destination folder
	 * @return the copy of this item
	 */
	public FileSystemItem copyTo(String folder) {
		return copyTo(folder, null);
	}

	/**
	 * Copies this item into a folder, as {@link #copyTo(String)} does, copying only the files that pass a filter.
	 *
	 * @param folder the absolute path of the destination folder
	 * @param filter the filter of the files, or {@code null} for all of them
	 * @return the copy of this item, or {@code null} if this is a file that does not pass the filter
	 */
	public FileSystemItem copyTo(String folder, FileSystemItem.Criteria filter) {
		FileSystemItem destination = null;
		if (isFile()) {
			if (filter == null || filter.testWithFalseResultForNullEntityOrTrueResultForNullPredicate(
					new FileSystemItem[] { this, this })) {
				destination = Streams.store(folder + "/" + getName(), toByteBuffer());
			}
		} else {
			File file = new File(folder + "/" + getName());
			file.mkdirs();
			for (FileSystemItem fileSystemItem : (filter == null ? getChildren() : findInChildren(filter))) {
				fileSystemItem.copyTo(file.getAbsolutePath(), filter);
			}
			destination = FileSystemItem.ofPath(file.getAbsolutePath());
		}
		return destination;
	}

	/**
	 * Tells whether another object is an item with the same absolute path.
	 *
	 * @param obj the other object
	 * @return {@code true} if the object is an item with the same absolute path
	 */
	@Override
	public boolean equals(Object obj) {
		return this == obj || obj instanceof FileSystemItem
				&& ((FileSystemItem) obj).getAbsolutePath().equals(this.getAbsolutePath());
	}

	/**
	 * Tells whether this item exists.
	 *
	 * @return {@code true} if this item exists
	 */
	public boolean exists() {
		String conventionedAbsolutePath = absolutePath.getValue();
		if (conventionedAbsolutePath == null) {
			conventionedAbsolutePath = computeConventionedAbsolutePath();
		}
		return conventionedAbsolutePath != null;
	}

	private void extractAndAddAllFoldersName(Set<String> folderRelPaths, String path) {
		int lastIndexOfSlash = path.lastIndexOf("/");
		if (lastIndexOfSlash != 1 && lastIndexOfSlash > 0) {
			String folder = path.substring(0, lastIndexOfSlash);
			if (!folderRelPaths.contains(folder)) {
				folderRelPaths.add(folder);
				extractAndAddAllFoldersName(folderRelPaths, folder);
			}
		}
	}

	/**
	 * Returns the nested children of this folder or archive that pass a filter, the entries of the nested archives
	 * included.
	 *
	 * @param filter the filter, whose predicates receive the child and this item
	 * @return the children found
	 */
	public Collection<FileSystemItem> findInAllChildren(FileSystemItem.Criteria filter) {
		return findIn(this::getAllChildren0, filter, false, ConcurrentHashMap::newKeySet);
	}

	/**
	 * Returns the nested children of this folder or archive that pass a filter, collected in a collection created by a
	 * supplier.
	 *
	 * @param filter the filter, whose predicates receive the child and this item
	 * @param setSupplier the supplier of the collection where the children found are added
	 * @return the collection with the children found
	 */
	public Collection<FileSystemItem> findInAllChildren(
		FileSystemItem.Criteria filter,
		Supplier<Collection<FileSystemItem>> setSupplier
	) {
		return findIn(this::getAllChildren0, filter, false, setSupplier);
	}

	/**
	 * Returns the direct children of this folder or archive that pass a filter.
	 *
	 * @param filter the filter, whose predicates receive the child and this item
	 * @return the children found
	 */
	public Collection<FileSystemItem> findInChildren(FileSystemItem.Criteria filter) {
		return findIn(this::getChildren0, filter, false, ConcurrentHashMap::newKeySet);
	}

	/**
	 * Returns the direct children of this folder or archive that pass a filter, collected in a collection created by a
	 * supplier.
	 *
	 * @param filter the filter, whose predicates receive the child and this item
	 * @param setSupplier the supplier of the collection where the children found are added
	 * @return the collection with the children found
	 */
	public Collection<FileSystemItem> findInChildren(
		FileSystemItem.Criteria filter,
		Supplier<Collection<FileSystemItem>> setSupplier
	) {
		return findIn(this::getChildren0, filter, false, setSupplier);
	}

	/**
	 * Returns the children of this folder or archive that pass a filter and, recursively, the children that pass it of
	 * the folders and archives found: unlike {@link #findInAllChildren(Criteria)}, it does not look into a container
	 * that does not pass the filter.
	 *
	 * @param filter the filter, whose predicates receive the child and its parent
	 * @return the children found
	 */
	public Collection<FileSystemItem> findRecursiveInChildren(FileSystemItem.Criteria filter) {
		Collection<FileSystemItem> fileSystemItems = ConcurrentHashMap.newKeySet();
		findRecursiveInChildren(filter, () -> fileSystemItems);
		return fileSystemItems;
	}


	private Collection<FileSystemItem> findRecursiveInChildren(
		FileSystemItem.Criteria filter,
		Supplier<Collection<FileSystemItem>> outputCollectionSupplier
	) {
		Collection<FileSystemItem> outputCollection = outputCollectionSupplier.get();
		for (FileSystemItem filteredItem : findIn(this::getChildren0, filter, false, ConcurrentHashMap::newKeySet)) {
			outputCollection.add(filteredItem);
			if (filteredItem.isContainer()) {
				filteredItem.findRecursiveInChildren(filter, outputCollectionSupplier);
			}
		}
		return outputCollection;
	}

	private Collection<FileSystemItem> findIn(
		Supplier<Collection<FileSystemItem>> fileSystemItemSupplier,
		FileSystemItem.Criteria filter,
		boolean firstMatch,
		Supplier<Collection<FileSystemItem>> outputCollectionSupplier
	) {
		Collection<FileSystemItem> fileSystemItems;
		try {
			fileSystemItems = fileSystemItemSupplier.get();
		} catch (Throwable exc) {
			ManagedLoggerRepository.logWarn(this.getClass()::getName, "Exception occurred while retrieving items from {}: ", getAbsolutePath(), Strings.formatMessage(exc));
			ManagedLoggerRepository.logInfo(this.getClass()::getName, "Trying to reset {} and reload items of ", getAbsolutePath());
			reset();
			fileSystemItems = fileSystemItemSupplier.get();
		}
		if (fileSystemItems == null) {
			return null;
		}
		Predicate<FileSystemItem[]> nativePredicate = filter.getOriginalPredicateOrTruePredicateIfPredicateIsNull();
		Collection<FileSystemItem> iteratedFISWithErrors = ConcurrentHashMap.newKeySet();
		BiFunction<Throwable, FileSystemItem[], Boolean> customExceptionHandler = filter.exceptionHandler;
		Predicate<FileSystemItem> filterPredicate = iteratedFileSystemItem -> {
			try {
				return nativePredicate.test(new FileSystemItem[] { iteratedFileSystemItem, this });
			} catch (ArrayIndexOutOfBoundsException | NullPointerException exc) {
				iteratedFISWithErrors.add(iteratedFileSystemItem);
				return false;
			} catch (Throwable exc) {
				if (customExceptionHandler == null) {
					throw exc;
				}
				iteratedFISWithErrors.add(iteratedFileSystemItem);
				return false;
			}
		};
		BiConsumer<FileSystemItem, Consumer<Consumer<Collection<FileSystemItem>>>> action = !firstMatch ?
			(child, outputCollectionHandler) -> {
				if (filterPredicate.test(child)) {
					outputCollectionHandler.accept(
						(outputCollection) -> {
							outputCollection.add(child);
						}
					);
				}
			} :
			(iteratedFileSystemItem, outputCollectionHandler) -> {
				if (filterPredicate.test(iteratedFileSystemItem)) {
					outputCollectionHandler.accept(
						(outputCollection) -> {
							outputCollection.add(iteratedFileSystemItem);
						}
					);
					IterableObjectHelper.terminateIteration();
				}
			};

		final Collection<FileSystemItem> result = IterableObjectHelper.iterateAndGet(
			IterationConfig.of(fileSystemItems)
			.parallelIf(
				filter.minimumCollectionSizeForParallelIterationPredicate != null ?
					filter.minimumCollectionSizeForParallelIterationPredicate::test :
					null
			)
			.withPriority(filter.priority)
			.withOutput(outputCollectionSupplier.get())
			.withAction(action)
		);

		if (!iteratedFISWithErrors.isEmpty()) {
			Predicate<FileSystemItem[]> nativePredicateWithExceptionManaging = filter.getPredicateOrTruePredicateIfPredicateIsNull();
			for (FileSystemItem child : iteratedFISWithErrors) {
				FileSystemItem[] childAndThis = { child, this };
				if (nativePredicateWithExceptionManaging.test(childAndThis)) {
					result.add(child);
				}
			}
			iteratedFISWithErrors.clear();
		}
		return result;
	}



	/**
	 * Returns the first of the nested children of this folder or archive.
	 *
	 * @return the first child, or {@code null} if there is none
	 */
	public FileSystemItem findFirstInAllChildren() {
		return findFirstInAllChildren(FileSystemItem.Criteria.create());
	}

	/**
	 * Returns the first of the nested children of this folder or archive that passes a filter.
	 *
	 * @param filter the filter, whose predicates receive the child and this item
	 * @return the child found, or {@code null} if no child passes the filter
	 */
	public FileSystemItem findFirstInAllChildren(FileSystemItem.Criteria filter) {
		return findIn(this::getAllChildren0, filter, true, ConcurrentHashMap::newKeySet).stream().findFirst().orElseGet(() -> null);
	}

	/**
	 * Returns the first child of this folder or archive: despite its name, it currently looks among all the nested
	 * children, as {@link #findFirstInAllChildren()} does.
	 *
	 * @return the first child, or {@code null} if there is none
	 */
	public FileSystemItem findFirstInChildren() {
		return findFirstInAllChildren(FileSystemItem.Criteria.create());
	}

	/**
	 * Returns the first direct child of this folder or archive that passes a filter.
	 *
	 * @param filter the filter, whose predicates receive the child and this item
	 * @return the child found, or {@code null} if no child passes the filter
	 */
	public FileSystemItem findFirstInChildren(FileSystemItem.Criteria filter) {
		return findIn(this::getChildren0, filter, true, ConcurrentHashMap::newKeySet).stream().findFirst().orElseGet(() -> null);
	}

	/**
	 * Returns the absolute path of this item, which continues inside the archives for their entries.
	 *
	 * @return the absolute path
	 */
	public String getAbsolutePath() {
		return absolutePath.getKey();
	}

	/**
	 * Returns the root of the file system that contains this item, such as {@code C:} or {@code /}.
	 *
	 * @return the root, or {@code null} if this item is a root
	 */
	public FileSystemItem getRoot() {
		FileSystemItem parent = getParent();
		while (parent != null) {
			if (parent.isRoot()) {
				return parent;
			}
			parent = parent.getParent();
		}
		return null;
	}

	/**
	 * Returns all the parents of this item, from the nearest one to the root.
	 *
	 * @return the parents
	 */
	public Collection<FileSystemItem> getAllParents() {
		Collection<FileSystemItem> allParents = newCollectionSupplier.get();
		FileSystemItem parent = getParent();
		while (parent != null) {
			allParents.add(parent);
			parent = parent.getParent();
		}
		return Collections.unmodifiableCollection(allParents);
	}

	/**
	 * Returns all the nested children of this folder or archive, the entries of the nested archives included.
	 *
	 * @return the children, or {@code null} if this item is not a folder or an archive
	 */
	public Collection<FileSystemItem> getAllChildren() {
		return Optional.ofNullable(getAllChildren0()).map(children ->  Collections.unmodifiableCollection(children)).orElseGet(() -> null);
	}

	private Collection<FileSystemItem> getAllChildren0() {
		Collection<FileSystemItem> allChildren = this.allChildren;
		if (allChildren == null) {
			allChildren = Synchronizer.execute(instanceId, () -> {
				Collection<FileSystemItem> allChildrenTemp = this.allChildren;
				if (allChildrenTemp == null) {
					allChildrenTemp = this.allChildren = loadAllChildren();
				}
				return allChildrenTemp;
			});
		}
		return allChildren;
	}

	/**
	 * Returns the direct children of this folder or archive.
	 *
	 * @return the children, or {@code null} if this item is not a folder or an archive
	 */
	public Collection<FileSystemItem> getChildren() {
		return Optional.ofNullable(getChildren0()).map(children -> Collections.unmodifiableCollection(children)).orElseGet(() -> null);
	}

	private Collection<FileSystemItem> getChildren0() {
		Collection<FileSystemItem> children = this.children;
		if (children == null) {
			children = Synchronizer.execute(instanceId, () -> {
				Collection<FileSystemItem> childrenTemp = this.children;
				if (childrenTemp == null) {
					childrenTemp = this.children = loadChildren();
				}
				return childrenTemp;
			});
		}
		return children;
	}

	/**
	 * Returns the extension of the name of this item, such as {@code jar}.
	 *
	 * @return the extension, or {@code null} if this item is a folder or its name has no extension
	 */
	public String getExtension() {
		String extension = null;
		String name = getName();
		if (!isFolder() && name.contains(".")) {
			extension = name.substring(name.lastIndexOf(".") + 1);
		}
		return extension;
	}

	/**
	 * Returns the name of this item, that is the last element of its path.
	 *
	 * @return the name
	 */
	public String getName() {
		String absolutePath = getAbsolutePath();
		if (!isRoot()) {
			return absolutePath.substring(absolutePath.lastIndexOf("/") + 1);
		} else {
			return absolutePath;
		}
	}

	/**
	 * Returns the parents of this item that pass a filter.
	 *
	 * @param filter the filter, whose predicates receive the parent and this item
	 * @return the parents found
	 */
	public Collection<FileSystemItem> findInAllParents(FileSystemItem.Criteria filter) {
		return findIn(this::getAllParents, filter, false, ConcurrentHashMap::newKeySet);
	}

	/**
	 * Returns the parents of this item that pass a filter, collected in a collection created by a supplier.
	 *
	 * @param filter the filter, whose predicates receive the parent and this item
	 * @param setSupplier the supplier of the collection where the parents found are added
	 * @return the collection with the parents found
	 */
	public Collection<FileSystemItem> findInAllParents(
		FileSystemItem.Criteria filter,
		Supplier<Collection<FileSystemItem>> setSupplier
	) {
		return findIn(this::getAllParents, filter, false, setSupplier);
	}

	/**
	 * Returns the nearest parent of this item that passes a filter.
	 *
	 * @param filter the filter, whose predicates receive the parent and this item
	 * @return the parent found, or {@code null} if no parent passes the filter
	 */
	public FileSystemItem findFirstInAllParents(FileSystemItem.Criteria filter) {
		return findIn(this::getAllParents, filter, true, ConcurrentHashMap::newKeySet).stream().findFirst().orElseGet(() -> null);
	}

	/**
	 * Returns the parent of this item: for an entry, the folder of the archive or the archive itself.
	 *
	 * @return the parent, or {@code null} if this item is a root
	 */
	public FileSystemItem getParent() {
		FileSystemItem parent = this.parent;
		if (parent != null) {
			return parent;
		} else if (isRoot()) {
			return null;
		} else {
			String conventionedPath = absolutePath.getValue();
			if (conventionedPath != null) {
				if (conventionedPath.endsWith("/")) {
					int offset = -1;
					if (conventionedPath.endsWith(IterableZipContainer.PATH_SUFFIX)) {
						offset = -IterableZipContainer.PATH_SUFFIX.length();
					}
					conventionedPath = conventionedPath.substring(0, conventionedPath.length() + offset);
				}
				conventionedPath = conventionedPath.substring(0, conventionedPath.lastIndexOf("/")) + "/";
				try {
					return FileSystemItem.ofPath(
						absolutePath.getKey().substring(0, absolutePath.getKey().lastIndexOf("/")),
						conventionedPath
					);
				} catch (NullPointerException exc) {
					if (conventionedPath.equals("/")) {
						return FileSystemItem.ofPath(
							conventionedPath,
							conventionedPath
						);
					}
					throw exc;
				}
			} else {
				String absolutePath = getAbsolutePath();
				String parentAbsolutePath = absolutePath.substring(0, absolutePath.lastIndexOf("/"));
				if (isRoot(parentAbsolutePath)) {
					parentAbsolutePath = parentAbsolutePath.length() > 0 ? parentAbsolutePath : "/";
				}
				return this.parent = FileSystemItem.ofPath(parentAbsolutePath);
			}
		}
	}

	/**
	 * Returns the item that physically contains this one: the archive for an entry of an archive, otherwise the parent.
	 *
	 * @return the container
	 */
	public FileSystemItem getParentContainer() {
		FileSystemItem parentContainer = this.parentContainer;
		if (parentContainer != null) {
			return parentContainer;
		} else {
			computeConventionedAbsolutePath();
			parentContainer = this.parentContainer;
			if (parentContainer == null) {
				parentContainer = getParent();
			}
		}
		return parentContainer;
	}

	/**
	 * Returns the URL of this item: a {@code file:} URL, or a {@code jar:} URL for the entries of an archive.
	 *
	 * @return the URL
	 */
	public URL getURL() {
		try {
			return new URL(toURL());
		} catch (MalformedURLException exc) {
			return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}

	/**
	 * Tells whether this item is an archive, such as a jar file, also when it is contained in another archive.
	 *
	 * @return {@code true} if this item is an archive
	 */
	public boolean isArchive() {
		return computeConventionedAbsolutePathAndExecute(isArchive);
	}

	/**
	 * Tells whether this item is contained, directly or not, in another item.
	 *
	 * @param fileSystemItem the other item
	 * @return {@code true} if the other item is a folder or an archive that contains this item
	 */
	public boolean isChildOf(FileSystemItem fileSystemItem) {
		String otherConventionedAbsolutePath = fileSystemItem.computeConventionedAbsolutePathAndExecute(conventionedAbsolutePath ->
			conventionedAbsolutePath.toString()
		);
		String thisConventionedAbsolutePath = computeConventionedAbsolutePathAndExecute(conventionedAbsolutePath ->
			conventionedAbsolutePath.toString()
		);
		if (isContainer.apply(otherConventionedAbsolutePath)) {
			if (isContainer.apply(thisConventionedAbsolutePath)) {
				return thisConventionedAbsolutePath.startsWith(otherConventionedAbsolutePath)
					&& !thisConventionedAbsolutePath.equals(otherConventionedAbsolutePath);
			}
			return thisConventionedAbsolutePath.startsWith(otherConventionedAbsolutePath);
		}
		return false;
	}

	/**
	 * Tells whether this item is contained in an archive.
	 *
	 * @return {@code true} if this item is an entry of an archive, or an archive contained in another one
	 */
	public boolean isCompressed() {
		return computeConventionedAbsolutePathAndExecute(isCompressed);
	}

	/**
	 * Tells whether this item can have children, that is whether it is a folder or an archive.
	 *
	 * @return {@code true} if this item is a folder or an archive
	 */
	public boolean isContainer() {
		return computeConventionedAbsolutePathAndExecute(isContainer);
	}

	/**
	 * Tells whether this item is a file: the archives are files.
	 *
	 * @return {@code true} if this item is not a folder
	 */
	public boolean isFile() {
		return !isFolder();
	}

	/**
	 * Tells whether this item is a folder, also when it is contained in an archive.
	 *
	 * @return {@code true} if this item is a folder
	 */
	public boolean isFolder() {
		return computeConventionedAbsolutePathAndExecute(isFolder);
	}

	/**
	 * Tells whether this item contains, directly or not, another item.
	 *
	 * @param fileSystemItem the other item
	 * @return {@code true} if this item is a folder or an archive that contains the other item
	 */
	public boolean isParentOf(FileSystemItem fileSystemItem) {
		String otherConventionedAbsolutePath = fileSystemItem.computeConventionedAbsolutePathAndExecute(conventionedAbsolutePath ->
			conventionedAbsolutePath.toString()
		);
		String thisConventionedAbsolutePath = computeConventionedAbsolutePathAndExecute(conventionedAbsolutePath ->
			conventionedAbsolutePath.toString()
		);
		if (isContainer.apply(thisConventionedAbsolutePath)) {
			if (isContainer.apply(otherConventionedAbsolutePath)) {
				return otherConventionedAbsolutePath.startsWith(thisConventionedAbsolutePath)
					&& !otherConventionedAbsolutePath.equals(thisConventionedAbsolutePath);
			}
			return otherConventionedAbsolutePath.startsWith(thisConventionedAbsolutePath);
		}
		return false;
	}

	/**
	 * Tells whether this item is the root of a file system, such as {@code C:} or {@code /}.
	 *
	 * @return {@code true} if this item is a root
	 */
	public boolean isRoot() {
		return isRoot(getAbsolutePath());
	}

	private boolean isRoot(String absolutePathStr) {
		return absolutePathStr.chars().filter(ch -> ch == '/').count() == 0 || absolutePathStr.equals("/");
	}

	private <T> T computeConventionedAbsolutePathAndExecute(Function<String, T> function) {
		return computeConventionedAbsolutePathAndExecute(function, null);
	}

	private <T> T computeConventionedAbsolutePathAndExecute(Function<String, T> function, NullPointerException exception){
		try {
			String conventionedAbsolutePath = computeConventionedAbsolutePath();
			return function.apply(conventionedAbsolutePath);
		} catch (NullPointerException exc) {
			if (exception == null) {
				ManagedLoggerRepository.logWarn(
					getClass()::getName,
					"Exception occurred while trying to compute conventioned absolute path of {}. Trying to repeat the operation.",
					absolutePath.getKey()
				);
				return computeConventionedAbsolutePathAndExecute(function, exc);
			} else {
				throw exception;
			}
		}
	}

	Collection<FileSystemItem> loadAllChildren() {
		if (isContainer()) {
			if (isCompressed() || isArchive()) {
				Predicate<IterableZipContainer.Entry> zipEntryPredicate = null;
				FileSystemItem parentContainerTemp = this;
				if (isArchive()) {
					zipEntryPredicate = zEntry -> !zEntry.getName().equals("/");
				} else if (isFolder()) {
					parentContainerTemp = parentContainer;
					zipEntryPredicate = zEntry -> zEntry.getAbsolutePath().startsWith(getAbsolutePath() + "/");
				}
				final FileSystemItem parentContainer = parentContainerTemp;
				boolean isJModArchive = Streams.isJModArchive(parentContainer.toByteBuffer());
				try (IterableZipContainer zipInputStream = IterableZipContainer
						.create(parentContainer.getAbsolutePath(), parentContainer.toByteBuffer())) {
					Set<String> folderRelPaths = new HashSet<>();
					Collection<FileSystemItem> allChildren = newCollectionSupplier.get();
					zipInputStream.findAllAndConvert(() -> allChildren, zipEntryPredicate, zEntry -> {
						FileSystemItem fileSystemItem = FileSystemItem
								.ofPath(parentContainer.getAbsolutePath() + "/" + zEntry.getName());
						fileSystemItem.absolutePath.setValue(
							parentContainer.computeConventionedAbsolutePath() + retrieveConventionedRelativePath(
								fileSystemItem, zipInputStream, zEntry, zEntry.getCleanedName()
							)
						);
						if (fileSystemItem.isArchive()) {
							Optional.ofNullable(fileSystemItem.getAllChildren())
									.ifPresent(fileSystemItemChildrens -> allChildren.addAll(fileSystemItemChildrens));
						}
						if (isJModArchive) {
							extractAndAddAllFoldersName(folderRelPaths, zEntry.getName());
						}
						return fileSystemItem;
					}, zEntry -> true);
					for (String folderRelPath : folderRelPaths) {
						FileSystemItem fileSystemItem = FileSystemItem
								.ofPath(zipInputStream.getAbsolutePath() + "/" + folderRelPath);
						if (fileSystemItem.parentContainer == null) {
							fileSystemItem.parentContainer = FileSystemItem.ofPath(zipInputStream.getAbsolutePath());
						}
						if (this.isParentOf(fileSystemItem)) {
							allChildren.add(fileSystemItem);
						}
					}
					return allChildren;
				}
			} else if (isFolder()) {
				Collection<FileSystemItem> children = getChildren();
				if (children != null) {
					Collection<FileSystemItem> allChildren = newCollectionSupplier.get();
					allChildren.addAll(children);
					children.forEach(child -> {
						Optional.ofNullable(child.getAllChildren())
								.map(allChildrenOfChild -> allChildren.addAll(allChildrenOfChild));
					});
					return allChildren;
				}
			}
		}
		return null;
	}

	Collection<FileSystemItem> loadChildren() {
		String conventionedAbsolutePath = computeConventionedAbsolutePath();
		if (isContainer()) {
			if (isCompressed()) {
				if (isArchive()) {
					Supplier<IterableZipContainer> zipInputStreamSupplier = () -> IterableZipContainer
							.create(getAbsolutePath(), toByteBuffer());
					return retrieveChildren(zipInputStreamSupplier, "");
				} else if (isFolder()) {
					Supplier<IterableZipContainer> zipInputStreamSupplier = () -> IterableZipContainer
							.create(parentContainer.getAbsolutePath(), parentContainer.toByteBuffer());
					return retrieveChildren(zipInputStreamSupplier,
							conventionedAbsolutePath.substring(
								conventionedAbsolutePath.lastIndexOf(IterableZipContainer.PATH_SUFFIX)
									+ IterableZipContainer.PATH_SUFFIX.length()
							)
					);
				}
			} else if (isArchive()) {
				String zipFilePath = conventionedAbsolutePath.substring(0,
						conventionedAbsolutePath.indexOf(IterableZipContainer.PATH_SUFFIX));
				File file = new File(zipFilePath);
				if (file.exists()) {
					try (FileInputStream fIS = FileInputStream.create(file)) {
						return retrieveChildren(() -> IterableZipContainer.create(fIS), conventionedAbsolutePath
							.replaceFirst(zipFilePath + IterableZipContainer.PATH_SUFFIX, ""));
					}
				}
			} else {
				File file = new File(conventionedAbsolutePath);
				if (file.exists()) {
					return IterableObjectHelper.iterateAndGet(
						IterationConfig.ofNullable(file.listFiles())
						.withOutput(newCollectionSupplier.get())
						.withAction((fl, outputCollectionHandler) -> {
							outputCollectionHandler.accept(
								(outputCollection) -> {
									outputCollection.add(FileSystemItem.ofPath(fl.getAbsolutePath()));
								}
							);
						})
					);
				}
			}
		}
		return null;
	}

	/**
	 * Reloads this item from the file system: its cached children and content are discarded, together with the
	 * resources linked to it, such as the cached archives. See {@link #refresh(boolean)}.
	 *
	 * @return this item
	 */
	public FileSystemItem refresh() {
		return refresh(true);
	}

	/**
	 * Reloads this item from the file system: its cached children and content are discarded and its path is computed
	 * again.
	 *
	 * @param removeLinkedResourcesFromCache if {@code true}, also removes from the cache the resources linked to this
	 * item and to its children, such as their content and the opened archives
	 * @return this item
	 */
	public FileSystemItem refresh(boolean removeLinkedResourcesFromCache) {
		reset(removeLinkedResourcesFromCache);
		computeConventionedAbsolutePath();
		return this;
	}

	private void removeFromCache(FileSystemItem fileSystemItem, boolean removeFromCache) {
		Cache.pathForContents.remove(fileSystemItem.getAbsolutePath(), true);
		IterableZipContainer zipContainer = Cache.pathForIterableZipContainers.get(fileSystemItem.getAbsolutePath());
		if (zipContainer != null) {
			zipContainer.destroy();
		}
		if (removeFromCache) {
			Cache.pathForFileSystemItems.remove(fileSystemItem.getAbsolutePath(), true);
		}
	}

	/**
	 * Discards the cached children and content of this item, which are loaded again the next time that they are needed,
	 * together with the resources linked to it.
	 *
	 * @return this item
	 */
	public FileSystemItem reset() {
		return reset(true);
	}

	/**
	 * Discards the cached children and content of this item, which are loaded again the next time that they are needed.
	 *
	 * @param removeLinkedResourcesFromCache if {@code true}, also removes from the cache the resources linked to this
	 * item and to its children, such as their content and the opened archives
	 * @return this item
	 */
	public FileSystemItem reset(boolean removeLinkedResourcesFromCache) {
		return clear(removeLinkedResourcesFromCache, false);
	}

	/**
	 * Discards the cached children and content of this item and removes it from the cache, together with its children:
	 * the next request for its path creates a new item. The files are not deleted.
	 */
	public void destroy() {
		clear(true, true);
	}

	FileSystemItem clear(boolean removeLinkedResourcesFromCache, boolean removeFromCache) {
		return Synchronizer.execute(instanceId, () -> {
			Collection<FileSystemItem> allChildren = this.allChildren;
			Collection<FileSystemItem> children = this.children;
			this.allChildren = null;
			this.children = null;
			if (allChildren != null) {
				for (FileSystemItem child : allChildren) {
					Synchronizer.execute(child.instanceId, () -> {
						child.absolutePath.setValue(null);
						child.parentContainer = null;
						child.parent = null;
						child.allChildren = null;
						child.children = null;
						clearJavaClassWrapper(child);
						if (removeLinkedResourcesFromCache) {
							removeFromCache(child, removeFromCache);
						}
					});
				}
			} else if (children != null) {
				for (FileSystemItem child : children) {
					child.clear(removeLinkedResourcesFromCache, removeFromCache);
				}
			}
			absolutePath.setValue(null);
			parentContainer = null;
			parent = null;
			clearJavaClassWrapper(this);
			if (removeLinkedResourcesFromCache) {
				removeFromCache(this, removeFromCache);
			}
			return removeFromCache ? null : this;
		});
	}

	private void clearJavaClassWrapper(FileSystemItem fileSystemItem) {
		AtomicReference<JavaClass> javaClassWrapper = fileSystemItem.javaClassWrapper;
		if (javaClassWrapper != null) {
			JavaClass javaClass = javaClassWrapper.get();
			if (javaClass != null) {
				javaClass.close();
			} else {
				Synchronizer.execute(instanceId + "_loadJavaClass", () -> {
					fileSystemItem.javaClassWrapper = null;
				});
			}
		}
	}

	private Collection<FileSystemItem> retrieveChildren(Supplier<IterableZipContainer> zipInputStreamSupplier,
			String itemToSearch) {
		try (IterableZipContainer zipInputStream = zipInputStreamSupplier.get()) {
			final String itemToSearchRegEx = itemToSearch.replace("/", "\\/") + "(.*?)\\/";
			Pattern itemToSearchRegExPattern = Pattern.compile(itemToSearchRegEx);
			boolean isJModArchive = Streams.isJModArchive(zipInputStream.toByteBuffer());
			Set<String> folderRelPaths = new HashSet<>();
			Collection<FileSystemItem> children = newCollectionSupplier.get();
			zipInputStream.findAllAndConvert(() -> children, (zEntry) -> {
				String nameToTest = zEntry.getName();
				nameToTest += nameToTest.endsWith("/") ? "" : "/";
				if (isJModArchive && nameToTest.matches(itemToSearchRegEx)) {
					String childRelPath = itemToSearch
							+ Strings.extractAllGroups(itemToSearchRegExPattern, nameToTest).get(1).get(0) + "/";
					if (!folderRelPaths.contains(childRelPath)) {
						folderRelPaths.add(childRelPath);
						FileSystemItem fileSystemItem = FileSystemItem
								.ofPath(zEntry.getParentContainer().getAbsolutePath() + "/" + childRelPath);
						if (fileSystemItem.parentContainer == null) {
							fileSystemItem.parentContainer = FileSystemItem
									.ofPath(zEntry.getParentContainer().getAbsolutePath());
						}
						if (this.isParentOf(fileSystemItem)) {
							children.add(fileSystemItem);
						}
					}
				}
				return nameToTest.matches(itemToSearchRegEx)
						&& nameToTest.replaceFirst(itemToSearchRegEx, "").length() == 0;
			}, (zEntry) -> {
				FileSystemItem fileSystemItem = FileSystemItem.ofPath(zEntry.getAbsolutePath());
				if (fileSystemItem.parentContainer == null) {
					fileSystemItem.parentContainer = FileSystemItem
							.ofPath(zEntry.getParentContainer().getAbsolutePath());
				}
				return fileSystemItem;
			}, zEntry -> false);
			return children;
		}
	}

	private String retrieveConventionedAbsolutePath(String realAbsolutePath, String relativePath) {
		File file = new File(realAbsolutePath);
		if (file.exists()) {
			if (relativePath.isEmpty()) {
				if (file.isDirectory()) {
					return realAbsolutePath + (realAbsolutePath.endsWith("/") ? "" : "/");
				} else {
					try {
						if (Streams.isArchive(file)) {
							return realAbsolutePath + IterableZipContainer.PATH_SUFFIX;
						} else {
							return realAbsolutePath;
						}
					} catch (IOException exc) {
						ManagedLoggerRepository.logWarn(this.getClass()::getName, "Exception occurred while calling isArchive on file {}: {}", file.getAbsolutePath(),
								exc.getMessage());
						return realAbsolutePath;
					}
				}
			} else {
				try (FileInputStream fileInputStream = FileInputStream.create(file)) {
					return fileInputStream.getAbsolutePath() + IterableZipContainer.PATH_SUFFIX + retrieveConventionedRelativePath(
						fileInputStream.toByteBuffer(),
						fileInputStream.getAbsolutePath(),
						relativePath
					);
				} catch (FileSystemItemNotFoundException exc) {
					return null;
				}
			}
		} else if (realAbsolutePath.chars().filter(ch -> ch == '/').count() > 1) {
			String pathToTest = realAbsolutePath.substring(0, realAbsolutePath.lastIndexOf("/"));
			relativePath = realAbsolutePath.replace(pathToTest + "/", "") + (relativePath.isEmpty() ? "" : "/")
					+ relativePath;
			return retrieveConventionedAbsolutePath(pathToTest, relativePath);
		} else {
			return null;
		}
	}

	private String retrieveConventionedRelativePath(
			ByteBuffer zipInputStreamAsBytes,
			String zipInputStreamName,
			String relativePath
    ) {
		return retrieveConventionedRelativePath(zipInputStreamAsBytes, zipInputStreamName, relativePath, null);
	}

	private synchronized String retrieveConventionedRelativePath(
		ByteBuffer zipInputStreamAsBytes,
		String zipInputStreamName,
		String relativePath,
		NullPointerException initialException
	) {
		Class<? extends IterableZipContainer> iterableZipContainerType = null;
		try {
			try (IterableZipContainer zIS = IterableZipContainer.create(zipInputStreamName, zipInputStreamAsBytes);) {
				if (zIS == null) {
					return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(
						new FileSystemItemNotFoundException("Absolute path \"" + absolutePath.getKey() + "\" not exists")
					);
				}
				iterableZipContainerType = zIS.getClass();
				Predicate<IterableZipContainer.Entry> zipEntryPredicate = zEntry -> {
					return zEntry.getName().equals(relativePath) || zEntry.getName().equals(relativePath + "/");
				};
				String temp = relativePath;
				while (temp != null) {
					int lastIndexOfSlash = temp.lastIndexOf("/");
					final String temp2 = lastIndexOfSlash != -1 ? temp.substring(0, lastIndexOfSlash) : temp;
					zipEntryPredicate = zipEntryPredicate
							.or(zEntry -> zEntry.getName().equals(temp2) || zEntry.getName().equals(temp2 + "/"));
					if (lastIndexOfSlash == -1) {
						temp = null;
					} else {
						temp = temp2;
					}
				}
				Collection<IterableZipContainer.Entry> zipEntries = zIS.findAll(
					zipEntryPredicate,
					zEntry -> false
				);
				if (!zipEntries.isEmpty()) {
					IterableZipContainer.Entry zipEntry = Collections.max(
						zipEntries,
						Comparator.comparing(zipEntryW ->
							zipEntryW.getName().split("/").length
						)
					);
					return retrieveConventionedRelativePath(this, zIS, zipEntry, relativePath);
				} else if (Streams.isJModArchive(zipInputStreamAsBytes)) {
					try (IterableZipContainer zIS2 = IterableZipContainer.create(zipInputStreamName, zipInputStreamAsBytes)) {
						iterableZipContainerType = zIS2.getClass();
						if (zIS2.findFirst(zipEntry -> zipEntry.getName().startsWith(relativePath + "/"),
								zipEntry -> false) != null) {
							// in case of JMod files folder
							return retrieveConventionedRelativePath(this, zIS2, null, relativePath);
						}
						return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(
							new FileSystemItemNotFoundException(
								Strings.compile("Absolute path \"{}\" not exists", absolutePath.getKey())
							)
						);
					}
				} else {
					throw new FileSystemItemNotFoundException(Strings.compile("Absolute path \"{}\" not exists", absolutePath.getKey()));
				}
			}
		} catch (NullPointerException exc) {
			if (initialException != null) {
				return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(initialException);
			} else {
				ManagedLoggerRepository.logWarn(
					getClass()::getName,
					"Exception occurred while trying to compute conventioned relative path on {} (IterableZipContainer path: {})(relative path: {})(IterableZipContainer type: {}). Trying to repeat the operation.",
					absolutePath.getKey(), zipInputStreamName, relativePath,
					Optional.ofNullable(iterableZipContainerType).map(Class::getName).orElseGet(() -> "null")
				);
				return retrieveConventionedRelativePath(zipInputStreamAsBytes, zipInputStreamName, relativePath, exc);
			}
		}
	}

	private synchronized String retrieveConventionedRelativePath(FileSystemItem fileSystemItem, IterableZipContainer iZC,
			IterableZipContainer.Entry zipEntry, String relativePath1) {
		if (zipEntry != null) {
			String zipEntryCleanedName = zipEntry.getCleanedName();
			String relativePath2 = zipEntryCleanedName;
			if (relativePath2.endsWith("/")) {
				relativePath2 = relativePath2.substring(0, relativePath2.length() - 1);
			}
			relativePath2 = relativePath1.substring(relativePath2.length());
			if (relativePath2.startsWith("/")) {
				relativePath2 = relativePath2.replaceFirst("\\/", "");
			}
			if (relativePath2.isEmpty()) {
				if (fileSystemItem.parentContainer == null) {
					fileSystemItem.parentContainer = FileSystemItem
							.ofPath(zipEntry.getParentContainer().getAbsolutePath());
				}
				return zipEntryCleanedName
					+ (zipEntry.isArchive() ? IterableZipContainer.PATH_SUFFIX
								: "");
			} else {
				return zipEntryCleanedName + IterableZipContainer.PATH_SUFFIX + retrieveConventionedRelativePath(
					zipEntry.toByteBuffer(), zipEntry.getAbsolutePath(), relativePath2
				);
			}
			// in case of JMod files folder
		} else {
			if (fileSystemItem.parentContainer == null) {
				fileSystemItem.parentContainer = FileSystemItem.ofPath(iZC.getAbsolutePath());
			}
			return iZC.getAbsolutePath() + IterableZipContainer.PATH_SUFFIX + relativePath1 + "/";
		}
	}

	/**
	 * Reloads the content of this file from the file system, or from its archive, into the cache.
	 *
	 * @return this item
	 */
	public FileSystemItem reloadContent() {
		return reloadContent(false);
	}

	/**
	 * Reloads the content of this file from the file system, or from its archive, into the cache.
	 *
	 * @param recomputeConventionedAbsolutePath if {@code true}, also computes again the internal path of the containing
	 * archives
	 * @return this item
	 */
	public FileSystemItem reloadContent(boolean recomputeConventionedAbsolutePath) {
		if (exists() && !isFolder()) {
			String absolutePath = getAbsolutePath();
			if (isCompressed()) {
				try (IterableZipContainer iterableZipContainer = IterableZipContainer.create(
					getParentContainer().reloadContent(recomputeConventionedAbsolutePath).getAbsolutePath())
				) {
					IterableZipContainer.Entry zipEntry = iterableZipContainer.findFirst(
						iteratedZipEntry ->
							iteratedZipEntry.getAbsolutePath().equals(absolutePath),
						iteratedZipEntry ->
							iteratedZipEntry.getAbsolutePath().equals(absolutePath)
					);
					Cache.pathForContents.upload(
						absolutePath, () -> {
							return zipEntry.toByteBuffer();
						}, true
					);
				}
			} else {
				Cache.pathForContents.upload(
					absolutePath, () -> {
						try (FileInputStream fIS = FileInputStream.create(getAbsolutePath())) {
							return fIS.toByteBuffer();
						}
					}, true
				);
			}
		}
		return this;
	}

	/**
	 * Returns the content of this file, loading it into the cache the first time: the content of an entry is read from
	 * its archive.
	 *
	 * @return the content, or {@code null} if this item is a folder or does not exist
	 */
	public ByteBuffer toByteBuffer() {
		return Executor.get(this::toByteBuffer0, 2);
	}

	/**
	 * Returns a copy of the content of this file.
	 *
	 * @return the content
	 */
	public byte[] toByteArray() {
		return BufferHandler.toByteArray(toByteBuffer());
	}

	private ByteBuffer toByteBuffer0() {
		String absolutePath = getAbsolutePath();
		ByteBuffer resource = Cache.pathForContents.get(absolutePath);
		if (resource != null) {
			return resource;
		}
		if (exists() && !isFolder()) {
			if (isCompressed()) {
				FileSystemItem parentContainer = getParentContainer();
				FileSystemItem superParentContainer = parentContainer;
				while (superParentContainer.getParentContainer() != null && superParentContainer.getParentContainer().isArchive()) {
					superParentContainer = superParentContainer.getParentContainer();
				}
				Collection<FileSystemItem> superParentAllChildren = superParentContainer.getAllChildren();
				FileSystemItem randomFIS = IterableObjectHelper.getRandom(superParentAllChildren);
				while (randomFIS.getAbsolutePath() == this.getAbsolutePath() && superParentAllChildren.size() > 1) {
					randomFIS = IterableObjectHelper.getRandom(superParentAllChildren);
				}
				if ((Cache.pathForContents.get(randomFIS.getAbsolutePath())) == null) {
					FileSystemItem finalRandomFIS = randomFIS;
					FileSystemItem superParentContainerFinal = superParentContainer;
					Synchronizer.execute(superParentContainer.instanceId, () -> {
						if ((Cache.pathForContents.get(finalRandomFIS.getAbsolutePath()) == null)) {
							superParentContainerFinal.refresh().getAllChildren();
						}
					});
				}
				if (Cache.pathForContents.get(absolutePath) == null) {
					reloadContent(false);
				}
				return Cache.pathForContents.get(absolutePath);
			} else {
				return Cache.pathForContents.getOrUploadIfAbsent(
					absolutePath, () -> {
						try (FileInputStream fIS = FileInputStream.create(getAbsolutePath())) {
							return fIS.toByteBuffer();
						}
					}
				);
			}
		}
		return null;
	}

	/**
	 * Returns an input stream that reads the content of this file from memory.
	 *
	 * @return the input stream
	 */
	public InputStream toInputStream() {
		return new ByteBufferInputStream(toByteBuffer());
	}

	/**
	 * Returns the content of this class file as a {@link JavaClass}, which is created once and kept.
	 *
	 * @return the {@link JavaClass}, or {@code null} if this item is not a valid class file
	 */
	public JavaClass toJavaClass() {
		AtomicReference<JavaClass> javaClassWrapper = this.javaClassWrapper;
		if (javaClassWrapper != null) {
			return javaClassWrapper.get();
		} else {
			return Synchronizer.execute(instanceId + "_loadJavaClass", () -> {
				AtomicReference<JavaClass> javaClassWrapperInternalRef = this.javaClassWrapper;
				if (javaClassWrapperInternalRef != null) {
					return javaClassWrapperInternalRef.get();
				}
				try {
					return (this.javaClassWrapper = new AtomicReference<>(new JavaClass(this.toByteBuffer()) {

						@Override
						protected ByteBuffer getByteCode0() {
							return FileSystemItem.this.toByteBuffer();
						}

						@Override
						protected void setByteCode0(ByteBuffer byteCode) {}

						@Override
						public void close() {
							Synchronizer.execute(instanceId + "_loadJavaClass", () -> {
								AtomicReference<JavaClass> javaClassWrapperRef =
									FileSystemItem.this.javaClassWrapper;
								FileSystemItem.this.javaClassWrapper = null;
								javaClassWrapperRef.set(null);
							});
						}

					})).get();
				} catch (Throwable exc) {
					return (this.javaClassWrapper = new AtomicReference<>(null)).get();
				}
			});
		}
	}

	/**
	 * Deserializes the content of this file into an object.
	 *
	 * @param <S> the type of the object
	 * @return the object
	 */
	public <S extends Serializable> S toObject() {
		try (InputStream inputStream = toInputStream()) {
			return Objects.deserialize(inputStream);
		} catch (Throwable exc) {
			return org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}

	/**
	 * Returns the absolute path of this item.
	 *
	 * @return the absolute path
	 */
	@Override
	public String toString() {
		return absolutePath.getKey();
	}

	private String toURL() {
		String url = computeConventionedAbsolutePath();
		String prefix = "file:";
		if (!url.startsWith("/")) {
			prefix = prefix + "/";
		}
		if (isCompressed()) {
			prefix = "jar" +
			// getParentContainer().getExtension() +
					":" + prefix;
		}
		url = url.endsWith(IterableZipContainer.PATH_SUFFIX)
				? url.substring(0, url.lastIndexOf(IterableZipContainer.PATH_SUFFIX))
				: url;
		String uRLToRet = url.replace(IterableZipContainer.PATH_SUFFIX, isCompressed() ? "!/" : "/");
		url = Executor.get(() -> URLEncoder.encode(uRLToRet, StandardCharsets.UTF_8.name())).replace("%3A", ":")
				.replace("%21", "!").replace("%2F", "/");
		url = prefix + url;
		return isFolder() ? url.endsWith("/") ? url : url + "/"
				: url.endsWith("/") ? url.substring(0, url.length() - 1) : url;

	}


	/**
	 * Compares the absolute paths of this item and of another one.
	 *
	 * @param fileSystemItem the other item
	 * @return the result of the comparison of the absolute paths, or {@code -1} if the other item is {@code null}
	 */
	@Override
	public int compareTo(FileSystemItem fileSystemItem) {
		if(fileSystemItem == null) {
			return -1;
		}
		return this.getAbsolutePath().compareTo(fileSystemItem.getAbsolutePath());
	}

	/**
	 * How a file is recognized as a class file or as an archive: by its name, by its content, called signature, or by
	 * both. The labels, such as {@code checkFileName} or {@code checkFileName|checkFileSignature}, are the values of
	 * the {@code check-file-option} properties.
	 */
	public static enum CheckingOption {
		FOR_NAME("checkFileName"), FOR_SIGNATURE("checkFileSignature"),
		FOR_NAME_AND_SIGNATURE(FOR_NAME.label + "&" + FOR_SIGNATURE.label),
		FOR_NAME_OR_SIGNATURE(FOR_NAME.label + "|" + FOR_SIGNATURE.label),
		FOR_SIGNATURE_OR_NAME(FOR_SIGNATURE.label + "|" + FOR_NAME.label),
		FOR_SIGNATURE_AND_NAME(FOR_SIGNATURE.label + "&" + FOR_NAME.label);

		/**
		 * The checks of the files of a given type.
		 */
		public abstract static class ForFileOf {

			static class ArchiveType extends ForFileOf {

				ArchiveType() {
					super(file -> {
						String name = file.getName();
						return name.endsWith(".zip") || name.endsWith(".jar") || name.endsWith(".war")
								|| name.endsWith(".ear") || name.endsWith(".jmod");
					}, file -> Executor.get(() -> !file.isFolder() && Streams.isArchive(file.toByteBuffer())));
				}
			}

			static class ClassType extends ForFileOf {

				ClassType() {
					super(file -> {
						String name = file.getName();
						return name.endsWith(".class") && !name.endsWith("module-info.class")
								&& !name.endsWith("package-info.class");
					}, file -> Executor.get(() -> !file.isFolder() && Streams.isClass(file.toByteBuffer())));

				}

			}

			Predicate<FileSystemItem> fileNameChecker;

			Predicate<FileSystemItem> fileSignatureChecker;

			ForFileOf(Predicate<FileSystemItem> fileNameChecker, Predicate<FileSystemItem> fileSignatureChecker) {
				this.fileNameChecker = fileNameChecker;
				this.fileSignatureChecker = fileSignatureChecker;
			}

			FileSystemItem.Criteria toCriteria(CheckingOption checkFileOption) {
				if (checkFileOption.equals(CheckingOption.FOR_NAME)) {
					return FileSystemItem.Criteria.forAllFileThat(fileNameChecker);
				} else if (checkFileOption.equals(CheckingOption.FOR_SIGNATURE)) {
					return FileSystemItem.Criteria.forAllFileThat(fileSignatureChecker);
				} else if (checkFileOption.equals(CheckingOption.FOR_NAME_OR_SIGNATURE)) {
					return FileSystemItem.Criteria.forAllFileThat(fileNameChecker.or(fileSignatureChecker));
				} else if (checkFileOption.equals(CheckingOption.FOR_SIGNATURE_OR_NAME)) {
					return FileSystemItem.Criteria.forAllFileThat(fileSignatureChecker.or(fileNameChecker));
				} else if (checkFileOption.equals(CheckingOption.FOR_NAME_AND_SIGNATURE)) {
					return FileSystemItem.Criteria.forAllFileThat(fileNameChecker.and(fileSignatureChecker));
				}  else if (checkFileOption.equals(CheckingOption.FOR_SIGNATURE_AND_NAME)) {
					return FileSystemItem.Criteria.forAllFileThat(fileSignatureChecker.and(fileNameChecker));
				}
				return null;
			}

			FileSystemItem.Criteria toCriteria(String checkFileOptionLabel) {
				return toCriteria(CheckingOption.forLabel(checkFileOptionLabel));
			}
		}

		/**
		 * Returns the option with a given label.
		 *
		 * @param label the label, such as {@code checkFileName&checkFileSignature}
		 * @return the option, or {@code null} if no option has that label
		 */
		public static CheckingOption forLabel(String label) {
			for (CheckingOption item : CheckingOption.values()) {
				if (item.label.equals(label)) {
					return item;
				}
			}
			return null;
		}

		private String label;

		private CheckingOption(String label) {
			this.label = label;
		}

		/**
		 * Returns the label of this option.
		 *
		 * @return the label
		 */
		public String getLabel() {
			return label;
		}

	}

	/**
	 * A filter of items, used by the {@code find} methods: its predicates receive an array whose first element is the
	 * item to test and whose second element is the item where the search started. It also sets how the items are
	 * iterated and how the exceptions thrown by the predicates are handled.
	 */
	public static class Criteria extends org.burningwave.core.Criteria.Simple<FileSystemItem[], Criteria> {

		private final static BiFunction<Throwable, FileSystemItem[], Boolean> defaultExceptionHandler;

		private BiFunction<Throwable, FileSystemItem[], Boolean> exceptionHandler;
		private Predicate<Collection<?>> minimumCollectionSizeForParallelIterationPredicate;

		private Long timeoutForTimedFindIn;
		private Integer priority;

		static {
			defaultExceptionHandler = (exception, childAndParent) -> {
				ManagedLoggerRepository.logError(FileSystemItem.Criteria.class::getName, "Could not scan " + childAndParent[0].getAbsolutePath(), exception);
				return false;
			};
		}

		private Criteria() {}

		/**
		 * Creates a filter without conditions, which all the items pass.
		 *
		 * @return the new filter
		 */
		public static Criteria create() {
			return new Criteria();
		}

		/**
		 * Creates a filter of the items that match a predicate, which also receives the item where the search started.
		 *
		 * @param predicate the predicate, which receives the item to test and the item where the search started
		 * @return the new filter
		 */
		public final static Criteria forAllFileThat(final BiPredicate<FileSystemItem, FileSystemItem> predicate) {
			return new Criteria()
					.allThoseThatMatch(childAndSuperParent -> predicate.test(childAndSuperParent[0], childAndSuperParent[1]));
		}

		/**
		 * Creates a filter of the items that match a predicate.
		 *
		 * @param predicate the predicate, which receives the item to test
		 * @return the new filter
		 */
		public final static Criteria forAllFileThat(final Predicate<FileSystemItem> predicate) {
			return new Criteria().allThoseThatMatch(childAndSuperParent -> predicate.test(childAndSuperParent[0]));
		}

		/**
		 * Creates a filter of the archives, recognized by their name, such as {@code .jar} or {@code .zip}, by their
		 * content, or by both.
		 *
		 * @param checkingOption how the archives are recognized
		 * @return the new filter
		 */
		public final static Criteria forArchiveTypeFiles(CheckingOption checkingOption) {
			return new CheckingOption.ForFileOf.ArchiveType().toCriteria(checkingOption);
		}

		/**
		 * Creates a filter of the archives, recognized as the label of a {@link CheckingOption} sets.
		 *
		 * @param checkingOption the label of the option, such as {@code checkFileName}
		 * @return the new filter
		 */
		public final static Criteria forArchiveTypeFiles(String checkingOption) {
			return new CheckingOption.ForFileOf.ArchiveType().toCriteria(checkingOption);
		}

		/**
		 * Creates a filter of the class files, recognized by their name, which ends with {@code .class} and is not
		 * {@code module-info.class} or {@code package-info.class}, by their content, or by both.
		 *
		 * @param checkingOption how the class files are recognized
		 * @return the new filter
		 */
		public final static Criteria forClassTypeFiles(CheckingOption checkingOption) {
			return new CheckingOption.ForFileOf.ClassType().toCriteria(checkingOption);
		}

		/**
		 * Creates a filter of the class files, recognized as the label of a {@link CheckingOption} sets.
		 *
		 * @param checkingOption the label of the option, such as {@code checkFileName}
		 * @return the new filter
		 */
		public final static Criteria forClassTypeFiles(String checkingOption) {
			return new CheckingOption.ForFileOf.ClassType().toCriteria(checkingOption);
		}

		/**
		 * Adds a condition: call {@link #and()} or {@link #or()} first if this filter already has conditions.
		 *
		 * @param predicate the predicate, which receives the item to test
		 * @return this filter
		 */
		public final Criteria allFileThat(final Predicate<FileSystemItem> predicate) {
			return this.allThoseThatMatch(childAndSuperParent -> predicate.test(childAndSuperParent[0]));
		}

		/**
		 * Adds a condition that also receives the item where the search started: call {@link #and()} or {@link #or()}
		 * first if this filter already has conditions.
		 *
		 * @param predicate the predicate, which receives the item to test and the item where the search started
		 * @return this filter
		 */
		public final Criteria allFileThat(final BiPredicate<FileSystemItem, FileSystemItem> predicate) {
			return this.allThoseThatMatch(childAndSuperParent -> predicate.test(childAndSuperParent[0], childAndSuperParent[1]));
		}

		/**
		 * Adds a condition that excludes the items whose absolute path matches a regular expression.
		 *
		 * @param regex the regular expression
		 * @return this filter
		 */
		public Criteria excludePathsThatMatch(String regex) {
			return allFileThat(file -> {
				return !file.getAbsolutePath().matches(regex);
			});
		}

		/**
		 * Sets the minimum number of items from which they are tested in parallel; a negative number disables the
		 * parallel iteration.
		 *
		 * @param value the minimum number of items
		 * @return this filter
		 */
		public Criteria setMinimumCollectionSizeForParallelIteration(int value) {
			this.minimumCollectionSizeForParallelIterationPredicate = coll -> value >= 0 && coll.size() >= value;
			return this;
		}

		/**
		 * Sets the predicate that tells whether a collection of items is tested in parallel.
		 *
		 * @param predicate the predicate, which receives the collection
		 * @return this filter
		 */
		public Criteria setMinimumCollectionSizeForParallelIteration(Predicate<Collection<?>> predicate) {
			this.minimumCollectionSizeForParallelIterationPredicate = predicate;
			return this;
		}

		/**
		 * Sets the priority of the threads that test the items.
		 *
		 * @param priority the thread priority, or {@code null} for the priority of the calling thread
		 * @return this filter
		 */
		public Criteria withPriority(Integer priority) {
			this.priority = priority;
			return this;
		}

		/**
		 * Adds a condition that excludes the items nested in a folder. With a relative path, it applies to every folder
		 * whose path ends with it and keeps the direct children of the folder; with an absolute path, it excludes all
		 * the items contained in the folder.
		 *
		 * @param path the path of the folder
		 * @param isAbsolute {@code true} if the path is absolute
		 * @return this filter
		 */
		public Criteria notRecursiveOnPath(String path, boolean isAbsolute) {
			path = Paths.clean(path);
			if (!isAbsolute) {
				path = "/" + path;
			}
			if (!path.endsWith("/")) {
				path += "/";
			}
			String slashedPath = path;
			String regex = isAbsolute ? "" :".*?" + path.replace("/", "\\/") + "[^\\/]*";
			return allFileThat(file -> {
				String absolutePath = file.getAbsolutePath();
				String slashedAbsolutePath = absolutePath + "/";
				boolean isContained =
					isAbsolute?
						slashedAbsolutePath.startsWith(slashedPath) :
						slashedAbsolutePath.contains(slashedPath);
				return !isContained || absolutePath.matches(regex);
			});
		}

		/**
		 * Sets the handler of the exceptions thrown by the predicates: it receives the exception and the array of the
		 * items tested, and returns the result of the test.
		 *
		 * @param exceptionHandler the handler, or {@code null} to let the exceptions propagate
		 * @return this filter
		 */
		public final Criteria setExceptionHandler(BiFunction<Throwable, FileSystemItem[], Boolean> exceptionHandler) {
			this.exceptionHandler = exceptionHandler;
			return this;
		}

		/**
		 * Sets the default handler of the exceptions thrown by the predicates, which logs the exception and excludes
		 * the item.
		 *
		 * @return this filter
		 */
		public final Criteria enableDefaultExceptionHandler() {
			return setExceptionHandler(defaultExceptionHandler);
		}

		/**
		 * Tells whether this filter has no handler of the exceptions.
		 *
		 * @return {@code true} if there is no handler
		 */
		public boolean hasNoExceptionHandler() {
			return this.exceptionHandler == null;
		}

		/**
		 * Returns the handler of the exceptions thrown by the predicates.
		 *
		 * @return the handler, or {@code null}
		 */
		public BiFunction<Throwable, FileSystemItem[], Boolean> getExceptionHandler() {
			return this.exceptionHandler;
		}

		/**
		 * Returns the conditions of this filter as a predicate, which is {@code false} for every item if there are no
		 * conditions. If a test fails because the content of the item is not valid, the predicate reloads the content
		 * and tests the item again; the other exceptions go to the exception handler.
		 *
		 * @return the predicate
		 */
		@Override
		public Predicate<FileSystemItem[]> getPredicateOrFalsePredicateIfPredicateIsNull() {
			return nativePredicateToSomeExceptionManagedPredicate(super.getPredicateOrFalsePredicateIfPredicateIsNull());
		}

		/**
		 * Returns the conditions of this filter as a predicate, which is {@code true} for every item if there are no
		 * conditions. If a test fails because the content of the item is not valid, the predicate reloads the content
		 * and tests the item again; the other exceptions go to the exception handler.
		 *
		 * @return the predicate
		 */
		@Override
		public Predicate<FileSystemItem[]> getPredicateOrTruePredicateIfPredicateIsNull() {
			return nativePredicateToSomeExceptionManagedPredicate(super.getPredicateOrTruePredicateIfPredicateIsNull());
		}

		/**
		 * Returns the conditions of this filter as a predicate without exception handling, which is {@code false} for
		 * every item if there are no conditions.
		 *
		 * @return the predicate
		 */
		public Predicate<FileSystemItem[]> getOriginalPredicateOrFalsePredicateIfPredicateIsNull() {
			return super.getPredicateOrFalsePredicateIfPredicateIsNull();
		}

		/**
		 * Returns the conditions of this filter as a predicate without exception handling, which is {@code true} for
		 * every item if there are no conditions.
		 *
		 * @return the predicate
		 */
		public Predicate<FileSystemItem[]> getOriginalPredicateOrTruePredicateIfPredicateIsNull() {
			return super.getPredicateOrTruePredicateIfPredicateIsNull();
		}

		/**
		 * Returns the predicate that tells whether a collection of items is tested in parallel.
		 *
		 * @return the predicate, or {@code null}
		 */
		public Predicate<Collection<?>> getMinimumCollectionSizeForParallelIterationPredicate() {
			return minimumCollectionSizeForParallelIterationPredicate;
		}

		/**
		 * Returns the priority of the threads that test the items.
		 *
		 * @return the priority, or {@code null}
		 */
		public Integer getPriority() {
			return priority;
		}

		@Override
		protected Criteria logicOperation(
			Criteria leftCriteria, Criteria rightCriteria,
			Function<Predicate<FileSystemItem[]>,
			Function<Predicate<? super FileSystemItem[]>, Predicate<FileSystemItem[]>>> binaryOperator,
			Criteria targetCriteria
		) {
			targetCriteria = super.logicOperation(leftCriteria, rightCriteria, binaryOperator, targetCriteria);
			targetCriteria.exceptionHandler = rightCriteria.exceptionHandler == null ?
					leftCriteria.exceptionHandler : rightCriteria.exceptionHandler;
			Predicate<Collection<?>> minimumCollectionSizeForParallelIterationPredicate =
				rightCriteria.minimumCollectionSizeForParallelIterationPredicate == null ?
						leftCriteria.minimumCollectionSizeForParallelIterationPredicate :
						rightCriteria.minimumCollectionSizeForParallelIterationPredicate;
			targetCriteria.setMinimumCollectionSizeForParallelIteration(minimumCollectionSizeForParallelIterationPredicate);
			targetCriteria.priority = rightCriteria.priority == null ?
				leftCriteria.priority : rightCriteria.priority;
			targetCriteria.timeoutForTimedFindIn = rightCriteria.timeoutForTimedFindIn == null ?
					leftCriteria.timeoutForTimedFindIn : rightCriteria.timeoutForTimedFindIn;
			return targetCriteria;
		}

		private Predicate<FileSystemItem[]> nativePredicateToSomeExceptionManagedPredicate(
			Predicate<FileSystemItem[]> filterPredicate
		) {
			Predicate<FileSystemItem[]> finalFilterPredicate = childAndThis -> {
				try {
					try {
						return filterPredicate.test(childAndThis);
					} catch (ArrayIndexOutOfBoundsException exc) {
						String childAbsolutePath = childAndThis[0].getAbsolutePath();
						ManagedLoggerRepository.logWarn(this.getClass()::getName, "Exception occurred while analyzing {}", childAbsolutePath);
						ManagedLoggerRepository.logInfo(this.getClass()::getName, "Trying to reload content of {} and test it again", childAbsolutePath);
						childAndThis[0].reloadContent();
						return filterPredicate.test(childAndThis);
					} catch (NullPointerException exc) {
						String childAbsolutePath = childAndThis[0].getAbsolutePath();
						ManagedLoggerRepository.logWarn(this.getClass()::getName, "Exception occurred while analyzing {}", childAbsolutePath);
						ManagedLoggerRepository.logInfo(this.getClass()::getName, "Trying to reload content and conventioned absolute path of {} and test it again", childAbsolutePath);
						childAndThis[0].reloadContent(true);
						return filterPredicate.test(childAndThis);
					}
				} catch (Throwable exc) {
					if (exceptionHandler != null) {
						return exceptionHandler.apply(exc, childAndThis);
					}
					throw exc;
				}
			};
			return finalFilterPredicate;
		}

		/**
		 * Creates a copy of this filter, with the same conditions, exception handler and iteration settings.
		 *
		 * @return the copy
		 */
		@Override
		public Criteria createCopy() {
			Criteria copy = super.createCopy();
			copy.exceptionHandler = this.exceptionHandler;
			copy.minimumCollectionSizeForParallelIterationPredicate = this.minimumCollectionSizeForParallelIterationPredicate;
			copy.priority = this.priority;
			copy.timeoutForTimedFindIn = this.timeoutForTimedFindIn;
			return copy;
		}

	}


	/**
	 * The exception thrown when an item cannot be found.
	 */
	public static class NotFoundException extends RuntimeException {

		private static final long serialVersionUID = -6767561476829612304L;

		/**
		 * Creates the exception.
		 *
		 * @param message the message
		 */
		public NotFoundException(String message) {
	        super(message);
	    }

	}

	/**
	 * The ways of searching the children of an item, which apply the {@code find} methods with the same name.
	 */
	public static enum Find implements BiFunction<FileSystemItem, FileSystemItem.Criteria, Collection<FileSystemItem>> {
		IN_ALL_CHILDREN(FileSystemItem::findInAllChildren),
		RECURSIVE_IN_CHILDREN(FileSystemItem::findRecursiveInChildren),
		IN_CHILDREN(FileSystemItem::findInChildren),
		FIRST_IN_ALL_CHILDREN((fileSystemItem, filter) -> Arrays.asList(fileSystemItem.findFirstInAllChildren(filter))),
		FIRST_IN_CHILDREN((fileSystemItem, filter) -> Arrays.asList(fileSystemItem.findFirstInChildren(filter)));

		BiFunction<FileSystemItem, FileSystemItem.Criteria, Collection<FileSystemItem>> function;

		Find(BiFunction<FileSystemItem, FileSystemItem.Criteria, Collection<FileSystemItem>> function) {
			this.function = function;
		}

		/**
		 * Searches the children of an item.
		 *
		 * @param fileSystemItem the item
		 * @param criteria the filter
		 * @return the children found: for the modes that return the first child, a list with that child, or with
		 * {@code null} if no child passes the filter
		 */
		@Override
		public Collection<FileSystemItem> apply(FileSystemItem fileSystemItem, FileSystemItem.Criteria criteria) {
			return function.apply(fileSystemItem, criteria);
		}

		/**
		 * The functions that return the same way of searching for every item, used by
		 * {@link org.burningwave.core.classes.SearchConfig}.
		 */
		public static enum FunctionSupplier implements Function<FileSystemItem, FileSystemItem.Find> {
			OF_IN_ALL_CHILDREN(fileSystemItem -> Find.IN_ALL_CHILDREN),
			OF_RECURSIVE_IN_CHILDREN(fileSystemItem -> Find.RECURSIVE_IN_CHILDREN),
			OF_IN_CHILDREN(fileSystemItem -> Find.IN_CHILDREN),
			OF_FIRST_IN_ALL_CHILDREN(fileSystemItem -> FIRST_IN_ALL_CHILDREN),
			OF_FIRST_IN_CHILDREN(fileSystemItem -> FIRST_IN_CHILDREN);


			Function<FileSystemItem, FileSystemItem.Find> supplier;

			FunctionSupplier(Function<FileSystemItem, FileSystemItem.Find> supplier) {
				this.supplier = supplier;
			}

			/**
			 * Returns the way of searching the children of an item.
			 *
			 * @param fileSystemItem the item
			 * @return the way of searching
			 */
			@Override
			public Find apply(FileSystemItem fileSystemItem) {
				return supplier.apply(fileSystemItem);
			}

		}
	}

}