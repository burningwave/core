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
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Objects;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;
import static org.burningwave.core.assembler.StaticComponentContainer.Synchronizer;

import java.io.File;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.HashSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.burningwave.core.Closeable;
import org.burningwave.core.Component;

/**
 * A container of the entries of an archive, such as a zip, jar, war, ear or jmod file, also nested in another archive,
 * that is iterated entry by entry and keeps track of the current entry.
 * <p>
 * The jmod files are read by a container that can load the content of any of its entries at any time, and that is
 * shared through the cache of the containers. The other archives are read by a {@link ZipInputStream}, which reads the
 * entries in sequence: the content of one of its entries can only be loaded while it is the current entry, so the find
 * methods load it when their {@code loadZipEntryData} predicate is satisfied.
 */
public interface IterableZipContainer extends Closeable {
	/**
	 * An identifier of this interface, used to build the names of the locks on the archives.
	 */
	public final static String classId = Objects.getClassId(IterableZipContainer.class);
	/**
	 * The suffix that follows the path of an archive in the internal paths of its entries, returned by
	 * {@link #getConventionedAbsolutePath()}.
	 */
	public final static String PATH_SUFFIX = "///";

	/**
	 * Creates a container from the archive read by a stream.
	 *
	 * @param file the stream that reads the archive
	 * @return the new container, or {@code null} if the content is not an archive
	 */
	public static IterableZipContainer create(FileInputStream file) {
		return create(file.getAbsolutePath(), file);
	}

	/**
	 * Creates a container from an archive.
	 *
	 * @param file the archive
	 * @return the new container, or {@code null} if the file is not an archive
	 */
	public static IterableZipContainer create(File file) {
		return create(file.getAbsolutePath(), FileInputStream.create(file));
	}

	/**
	 * Creates a container from an entry that is itself an archive.
	 *
	 * @param zipEntry the entry
	 * @return the new container, or {@code null} if the entry is not an archive
	 */
	public static IterableZipContainer create(Entry zipEntry) {
		return create(zipEntry.getAbsolutePath(), zipEntry.toByteBuffer());
	}

	/**
	 * Creates a container from the archive with the given absolute path, which can also be the path of an entry of
	 * another archive.
	 *
	 * @param absolutePath the absolute path of the archive
	 * @return the new container, or {@code null} if the item is not an archive
	 */
	public static IterableZipContainer create(String absolutePath) {
		return create(absolutePath, FileSystemItem.ofPath(absolutePath).toByteBuffer());
	}

	/**
	 * Creates a container from the content of an archive.
	 *
	 * @param absolutePath the absolute path of the archive
	 * @param bytes the content of the archive
	 * @return the new container, or {@code null} if the content is not an archive
	 */
	@SuppressWarnings("resource")
	public static IterableZipContainer create(String absolutePath, ByteBuffer bytes) {
		if (Streams.isJModArchive(bytes)) {
			return createZipFile(absolutePath, bytes);
		} else if (Streams.isArchive(bytes)) {
			return new ZipInputStream(absolutePath, new ByteBufferInputStream(bytes));
		}
		return null;
	}

	/**
	 * Creates, from the content of an archive, a container that can load the content of any of its entries at any time,
	 * as the one used for the jmod files: the container is stored in the cache of the containers, and the method
	 * returns a copy of it whose iteration starts from the first entry.
	 *
	 * @param absolutePath the absolute path of the archive
	 * @param bytes the content of the archive
	 * @return a copy of the container
	 */
	static IterableZipContainer createZipFile(String absolutePath, ByteBuffer bytes) {
		final ZipFile zipFile = (ZipFile)Cache.pathForIterableZipContainers.getOrUploadIfAbsent(
			absolutePath, () -> new ZipFile(absolutePath, bytes)
		);
		try {
			return zipFile.duplicate();
		} catch (Throwable exc) {
			Synchronizer.execute(IterableZipContainer.classId + "_" + absolutePath, () -> {
				ZipFile oldZipFile = (ZipFile)Cache.pathForIterableZipContainers.get(absolutePath);
				if (oldZipFile == null || oldZipFile == zipFile || oldZipFile.isDestroyed) {
					Cache.pathForIterableZipContainers.upload(
						absolutePath, () -> new ZipFile(absolutePath, bytes), true
					);
				}
			});
			return Cache.pathForIterableZipContainers.get(absolutePath).duplicate();
		}
	}

	/**
	 * Creates a container from the content of an archive read by a stream.
	 *
	 * @param absolutePath the absolute path of the archive
	 * @param inputStream the stream that reads the archive
	 * @return the new container, or {@code null} if the content is not an archive
	 */
	@SuppressWarnings("resource")
	public static IterableZipContainer create(String absolutePath, InputStream inputStream) {
		ByteBufferInputStream iS = null;
		try {
			if (inputStream instanceof ByteBufferInputStream) {
				iS = new ByteBufferInputStream(((ByteBufferInputStream)inputStream).toByteBuffer());
			} else if (inputStream instanceof FileInputStream) {
				FileInputStream fileInputStream = (FileInputStream)inputStream;
				iS = new ByteBufferInputStream(fileInputStream.toByteBuffer());
			} else {
				iS = new ByteBufferInputStream(Streams.toByteBuffer(inputStream));
			}
			if (Streams.isJModArchive(iS.toByteBuffer())) {
				return createZipFile(absolutePath, iS.toByteBuffer());
			} else if (Streams.isArchive(iS.toByteBuffer())) {
				return new ZipInputStream(absolutePath, new ByteBufferInputStream(iS.toByteBuffer()));
			}
		} finally {
			try {
				if (iS != null) {
					iS.close();
				}
			} catch (Throwable exc) {
				ManagedLoggerRepository.logError(IterableZipContainer.class::getName, exc);
			}
		}
		return null;
	}


	/**
	 * Returns the internal path of the archive: its absolute path followed by {@link #PATH_SUFFIX}, where the path of
	 * an archive nested in another one starts with the internal path of the outer archive, as in
	 * {@code C:/libs/app.ear///lib/service.jar///}.
	 *
	 * @return the internal path of the archive
	 */
	public String getConventionedAbsolutePath();

	/**
	 * Returns the absolute path of the archive.
	 *
	 * @return the absolute path of the archive
	 */
	public String getAbsolutePath();

	/**
	 * Returns the container of the archive that contains this one.
	 *
	 * @return the container of the outer archive, or {@code null} if the archive is not nested in another one
	 */
	public IterableZipContainer getParent();

	/**
	 * Returns the content of the archive.
	 *
	 * @return the content of the archive
	 */
	public ByteBuffer toByteBuffer();

	/**
	 * Moves to the next entry, which becomes the current one, without loading its content.
	 *
	 * @param <Z> the type of the entry
	 * @return the next entry, or {@code null} if there are no more entries
	 */
	public <Z extends Entry> Z getNextEntry();

	/**
	 * Moves to the next entry, which becomes the current one, and loads its content if a predicate is satisfied.
	 *
	 * @param loadZipEntryData the predicate that tells whether to load the content of the entry
	 * @return the next entry, or {@code null} if there are no more entries
	 */
	public IterableZipContainer.Entry getNextEntry(Predicate<IterableZipContainer.Entry> loadZipEntryData);

	/**
	 * Returns a new container of the same archive, whose iteration starts from the first entry.
	 *
	 * @return the new container
	 */
	public default IterableZipContainer duplicate() {
		return IterableZipContainer.create(getAbsolutePath(), toByteBuffer());
	}

	/**
	 * Returns the current entry.
	 *
	 * @return the current entry, or {@code null} if there is none, for example before the first call to
	 * {@link #getNextEntry()} or after {@link #closeEntry()}
	 */
	public Entry getCurrentZipEntry();

	/**
	 * Returns the function that converts an entry met during the iteration into the entry that the find methods return:
	 * the entries of a {@link ZipInputStream} are converted into entries that can load their content after the
	 * iteration has moved on.
	 *
	 * @return the function that converts the entries
	 */
	public Function<Entry, Entry> getEntrySupplier();

	/**
	 * Closes the current entry, so that there is no current entry until the next call to {@link #getNextEntry()}.
	 */
	public void closeEntry();

	/**
	 * Iterates over the entries, from the current one to the last one, and converts the ones that satisfy a predicate.
	 *
	 * @param <T> the type of the converted entries
	 * @param zipEntryPredicate the predicate that selects the entries
	 * @param tSupplier the function that converts an entry
	 * @param loadZipEntryData the predicate that tells whether to load the content of a selected entry before
	 * converting it
	 * @return a {@link HashSet} with the converted entries
	 */
	public default <T> Collection<T> findAllAndConvert(
		Predicate<IterableZipContainer.Entry> zipEntryPredicate,
		Function<IterableZipContainer.Entry, T> tSupplier,
		Predicate<IterableZipContainer.Entry> loadZipEntryData
	) {
		return findAllAndConvert(HashSet::new, zipEntryPredicate, tSupplier, loadZipEntryData);
	}

	/**
	 * Iterates over the entries, from the current one to the last one, and converts the ones that satisfy a predicate
	 * into a collection.
	 *
	 * @param <T> the type of the converted entries
	 * @param supplier the supplier of the collection
	 * @param zipEntryPredicate the predicate that selects the entries
	 * @param tSupplier the function that converts an entry
	 * @param loadZipEntryData the predicate that tells whether to load the content of a selected entry before
	 * converting it
	 * @return the collection with the converted entries
	 */
	public default <T> Collection<T> findAllAndConvert(
		Supplier<Collection<T>> supplier,
		Predicate<IterableZipContainer.Entry> zipEntryPredicate,
		Function<IterableZipContainer.Entry, T> tSupplier,
		Predicate<IterableZipContainer.Entry> loadZipEntryData
	) {
		Collection<T> collection = supplier.get();
		Entry zipEntry = getCurrentZipEntry();
		if (zipEntry != null && zipEntryPredicate.test(zipEntry)) {
			if (loadZipEntryData.test(zipEntry)) {
				zipEntry.toByteBuffer();
			}
			collection.add(tSupplier.apply(zipEntry));
			closeEntry();
		}
		while((zipEntry = getNextEntry((zEntry) -> false)) != null) {
			if (zipEntryPredicate.test(zipEntry)) {
				if (loadZipEntryData.test(zipEntry)) {
					zipEntry.toByteBuffer();
				}
				collection.add(tSupplier.apply(zipEntry));
			}
			closeEntry();
		}
		return collection;
	}

	/**
	 * Iterates over the entries, from the current one, until it finds one that satisfies a predicate, and converts it.
	 *
	 * @param <T> the type of the converted entry
	 * @param zipEntryPredicate the predicate that selects the entry
	 * @param tSupplier the function that converts the entry
	 * @param loadZipEntryData the predicate that tells whether to load the content of the entry before converting it
	 * @return the converted entry, or {@code null} if no entry satisfies the predicate
	 */
	public default <T> T findFirstAndConvert(
		Predicate<IterableZipContainer.Entry> zipEntryPredicate,
		Function<IterableZipContainer.Entry, T> tSupplier,
		Predicate<IterableZipContainer.Entry> loadZipEntryData
	) {
		Entry zipEntry = getCurrentZipEntry();
		if (zipEntry != null && zipEntryPredicate.test(zipEntry)) {
			if (loadZipEntryData.test(zipEntry)) {
				zipEntry.toByteBuffer();
			}
			closeEntry();
			return tSupplier.apply(zipEntry);
		}
		while((zipEntry = getNextEntry(zEntry -> false)) != null) {
			if (zipEntryPredicate.test(zipEntry)) {
				if (loadZipEntryData.test(zipEntry)) {
					zipEntry.toByteBuffer();
				}
				T toRet = tSupplier.apply(zipEntry);
				closeEntry();
				return toRet;
			}
		}
		return null;
	}

	/**
	 * Iterates over the entries, from the current one to the last one, and converts the only one that satisfies a
	 * predicate: if more than one entry satisfies it, it throws an {@link Exception}, even though it does not declare
	 * it.
	 *
	 * @param <T> the type of the converted entry
	 * @param zipEntryPredicate the predicate that selects the entry
	 * @param tSupplier the function that converts the entry
	 * @param loadZipEntryData the predicate that tells whether to load the content of the entry before converting it
	 * @return the converted entry, or {@code null} if no entry satisfies the predicate
	 */
	public default <T> T findOneAndConvert(Predicate<IterableZipContainer.Entry> zipEntryPredicate, Function<IterableZipContainer.Entry, T> tSupplier, Predicate<IterableZipContainer.Entry> loadZipEntryData) {
		Collection<T> entriesFound = findAllAndConvert(
			zipEntryPredicate,
			tSupplier,
			loadZipEntryData
		);
		if (entriesFound.size() > 1) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Found more than one zip entry for predicate {}", zipEntryPredicate);
		}
		return entriesFound.stream().findFirst().orElseGet(() -> null);
	}

	/**
	 * Iterates over the entries, from the current one to the last one, and returns the only one that satisfies a
	 * predicate, converted by the {@linkplain #getEntrySupplier() entry supplier}: if more than one entry satisfies it,
	 * it throws an {@link Exception}, even though it does not declare it.
	 *
	 * @param zipEntryPredicate the predicate that selects the entry
	 * @param loadZipEntryData the predicate that tells whether to load the content of the entry
	 * @return the entry, or {@code null} if no entry satisfies the predicate
	 */
	public default IterableZipContainer.Entry findOne(Predicate<IterableZipContainer.Entry> zipEntryPredicate, Predicate<IterableZipContainer.Entry> loadZipEntryData) {
		return findOneAndConvert(
			zipEntryPredicate,
			getEntrySupplier(),
			loadZipEntryData
		);
	}

	/**
	 * Iterates over the entries, from the current one, until it finds one that satisfies a predicate, and returns it
	 * converted by the {@linkplain #getEntrySupplier() entry supplier}.
	 *
	 * @param zipEntryPredicate the predicate that selects the entry
	 * @param loadZipEntryData the predicate that tells whether to load the content of the entry
	 * @return the entry, or {@code null} if no entry satisfies the predicate
	 */
	public default IterableZipContainer.Entry findFirst(
		Predicate<IterableZipContainer.Entry> zipEntryPredicate,
		Predicate<IterableZipContainer.Entry> loadZipEntryData
	) {
		return findFirstAndConvert(
			zipEntryPredicate,
			getEntrySupplier(),
			loadZipEntryData
		);
	}

	/**
	 * Iterates over the entries, from the current one to the last one, and returns the ones that satisfy a predicate,
	 * converted by the {@linkplain #getEntrySupplier() entry supplier}.
	 *
	 * @param zipEntryPredicate the predicate that selects the entries
	 * @param loadZipEntryData the predicate that tells whether to load the content of a selected entry
	 * @return a {@link HashSet} with the entries
	 */
	public default Collection<IterableZipContainer.Entry> findAll(
		Predicate<IterableZipContainer.Entry> zipEntryPredicate,
		Predicate<IterableZipContainer.Entry> loadZipEntryData
	) {
		return findAll(HashSet::new, zipEntryPredicate, loadZipEntryData);
	}

	/**
	 * Iterates over the entries, from the current one to the last one, and puts the ones that satisfy a predicate,
	 * converted by the {@linkplain #getEntrySupplier() entry supplier}, into a collection.
	 *
	 * @param setSupplier the supplier of the collection
	 * @param zipEntryPredicate the predicate that selects the entries
	 * @param loadZipEntryData the predicate that tells whether to load the content of a selected entry
	 * @return the collection with the entries
	 */
	public default Collection<IterableZipContainer.Entry> findAll(
		Supplier<Collection<IterableZipContainer.Entry>> setSupplier,
		Predicate<IterableZipContainer.Entry> zipEntryPredicate,
		Predicate<IterableZipContainer.Entry> loadZipEntryData) {
		return findAllAndConvert(
			setSupplier,
			zipEntryPredicate,
			getEntrySupplier(),
			loadZipEntryData
		);
	}

	/**
	 * Destroys this container. The default implementation only removes from the cache of the containers, if requested,
	 * the container stored for the absolute path of this one.
	 *
	 * @param removeFromCache {@code true} to remove the container from the cache of the containers
	 */
	public default void destroy(boolean removeFromCache) {
		if (removeFromCache) {
			Cache.pathForIterableZipContainers.remove(getAbsolutePath(), true);
		}
	}

	/**
	 * Destroys this container and removes it from the cache of the containers, as
	 * {@link #destroy(boolean) destroy(true)} does.
	 */
	public default void destroy() {
		destroy(true);
	}

	/**
	 * An entry of an archive: a file or a folder inside it.
	 */
	public static interface Entry extends Component {

		/**
		 * Returns the container of the archive of this entry.
		 *
		 * @return the container of the archive
		 */
		public IterableZipContainer getParentContainer();

		/**
		 * Returns the internal path of the entry: the
		 * {@linkplain IterableZipContainer#getConventionedAbsolutePath() internal path} of its archive followed by the
		 * {@linkplain #getCleanedName() cleaned name} of the entry.
		 *
		 * @return the internal path of the entry
		 */
		public default String getConventionedAbsolutePath() {
			return getParentContainer().getConventionedAbsolutePath() + getCleanedName();
		}

		/**
		 * Returns the name of the entry without the leading slash, if any.
		 *
		 * @return the cleaned name of the entry
		 */
		public String getCleanedName();

		/**
		 * Returns the name of the entry as stored in the archive, that is its path inside the archive.
		 *
		 * @return the name of the entry
		 */
		public String getName();

		/**
		 * Returns the absolute path of the entry: the absolute path of its archive followed by the name of the entry.
		 *
		 * @return the absolute path of the entry
		 */
		public String getAbsolutePath();

		/**
		 * Tells whether the entry is a folder, that is whether its name ends with a slash.
		 *
		 * @return {@code true} if the entry is a folder
		 */
		public boolean isDirectory();

		/**
		 * Returns the content of the entry, loading it into the cache of the contents if it is not there.
		 *
		 * @return the content of the entry, or {@code null} if it cannot be loaded
		 */
		public ByteBuffer toByteBuffer();

		/**
		 * Returns a copy of the content of the entry.
		 *
		 * @return the content of the entry
		 */
		default public byte[] toByteArray() {
			return BufferHandler.toByteArray(toByteBuffer());
		}

		/**
		 * Tells whether the entry is an archive, from the first bytes of its content.
		 *
		 * @return {@code true} if the entry is an archive
		 */
		public boolean isArchive();

		/**
		 * Returns a stream that reads the content of the entry.
		 *
		 * @return a stream that reads the content of the entry
		 */
		default public InputStream toInputStream() {
			return new ByteBufferInputStream(toByteBuffer());
		}

	}
}


