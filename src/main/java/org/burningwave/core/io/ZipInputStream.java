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
import static org.burningwave.core.assembler.StaticComponentContainer.Paths;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.zip.ZipException;

import org.burningwave.core.function.Executor;
import org.burningwave.core.io.ZipInputStream.Entry.Attached;

/**
 * The {@link IterableZipContainer} that reads the entries of an archive in sequence, as a
 * {@link java.util.zip.ZipInputStream} does: the content of an entry can only be loaded while it is the current entry,
 * unless it is already in the cache of the contents. It is created by the {@code create} methods of
 * {@link IterableZipContainer}.
 */
@SuppressWarnings("unchecked")
public class ZipInputStream extends java.util.zip.ZipInputStream implements IterableZipContainer {
	String absolutePath;
	String conventionedAbsolutePath;
	IterableZipContainer parent;
	IterableZipContainer.Entry currentZipEntry;
	ByteBufferInputStream byteBufferInputStream;


	ZipInputStream(String absolutePath, InputStream inputStream) {
		super(inputStream);
		this.absolutePath = absolutePath;
	}

	ZipInputStream(String absolutePath, ByteBufferInputStream inputStream) {
		super(inputStream);
		this.absolutePath = absolutePath;
		this.byteBufferInputStream = inputStream;
	}

	@Override
	public Function<IterableZipContainer.Entry, org.burningwave.core.io.IterableZipContainer.Entry> getEntrySupplier() {
		return Entry.Detached::new;
	}

	@Override
	public IterableZipContainer getParent() {
		if (conventionedAbsolutePath == null) {
			getConventionedAbsolutePath();
		}
		return parent;
	}


	@Override
	public String getAbsolutePath() {
		return absolutePath;
	}


	@Override
	public String getConventionedAbsolutePath() {
		if (conventionedAbsolutePath == null) {
			synchronized (this) {
				if (parent != null) {
					conventionedAbsolutePath = parent.getConventionedAbsolutePath() + absolutePath.replace(parent.getAbsolutePath() + "/", "");
				} else {
					FileSystemItem zipFis = FileSystemItem.ofPath(absolutePath);
					if (zipFis.getParentContainer().isArchive()) {
						parent = IterableZipContainer.create(zipFis.getParentContainer().getAbsolutePath());
						return getConventionedAbsolutePath();
					} else {
						conventionedAbsolutePath = absolutePath;
					}
				}
				conventionedAbsolutePath += IterableZipContainer.PATH_SUFFIX;
			}
		}
		return conventionedAbsolutePath;
	}

	@Override
	public ByteBuffer toByteBuffer() {
		return byteBufferInputStream.toByteBuffer();
	}

	/**
	 * Returns a copy of the content of the archive.
	 *
	 * @return the content of the archive
	 */
	public byte[] toByteArray() {
		return BufferHandler.toByteArray(toByteBuffer());
	}

	@Override
    protected Entry.Attached createZipEntry(String name) {
		return new Entry.Attached(name, this);
    }


	@Override
	public Entry.Attached getNextEntry() {
		return (Attached)getNextEntry((zEntry) -> false);
	}

	@Override
	public synchronized IterableZipContainer.Entry getNextEntry(Predicate<IterableZipContainer.Entry> loadZipEntryData) {
		Executor.run(() -> {
			try {
				currentZipEntry = (Entry.Attached)super.getNextEntry();
			} catch (ZipException exc) {
				String message = exc.getMessage();
				ManagedLoggerRepository.logWarn(getClass()::getName, "Could not open zipEntry of {}: {}", absolutePath, message);
			}
		});
		if (currentZipEntry != null && loadZipEntryData.test(currentZipEntry)) {
			currentZipEntry.toByteBuffer();
		}
		return currentZipEntry;
	}

	/**
	 * Moves to the next entry, which becomes the current one, without loading its content, and returns it as a
	 * {@link Entry.Detached}, which can load its content also after the iteration has moved on.
	 *
	 * @return the next entry, or {@code null} if there are no more entries
	 */
	public synchronized IterableZipContainer.Entry getNextEntryAsDetached() {
		return getNextEntryAsDetached(zEntry -> false);
	}

	/**
	 * Moves to the next entry, which becomes the current one, loads its content if a predicate is satisfied, and
	 * returns it as a {@link Entry.Detached}, which can load its content also after the iteration has moved on.
	 *
	 * @param loadZipEntryData the predicate that tells whether to load the content of the entry
	 * @return the next entry, or {@code null} if there are no more entries
	 */
	public IterableZipContainer.Entry getNextEntryAsDetached(Predicate<IterableZipContainer.Entry> loadZipEntryData) {
		return Optional.ofNullable(
			getNextEntry(loadZipEntryData)).map(zipEntry ->	((Attached) zipEntry).convert()
		).orElseGet(
			() -> null
		);
	}

	@Override
	public IterableZipContainer.Entry getCurrentZipEntry() {
		return currentZipEntry;
	}

	/**
	 * Returns the current entry as a {@link Entry.Detached}, which can load its content also after the iteration has
	 * moved on.
	 *
	 * @return the current entry, detached from the iteration
	 */
	public IterableZipContainer.Entry convertCurrentZipEntry() {
		return ((Attached)getCurrentZipEntry()).convert();
	}


	@Override
	public synchronized void closeEntry() {
		if (currentZipEntry != null) {
			try {
				super.closeEntry();
			} catch (IOException exc) {
				ManagedLoggerRepository.logWarn(getClass()::getName, "Exception occurred while closing zipEntry {}: {}", Optional.ofNullable(getCurrentZipEntry()).map((zipEntry) -> zipEntry.getAbsolutePath()).orElseGet(() -> "null"), exc.getMessage());
			}
			currentZipEntry.close();
			currentZipEntry = null;
		}
	}

	/**
	 * Closes the current entry and the stream: an {@link IOException} is thrown even though it is not declared.
	 */
	@Override
	public void close() {
		closeEntry();
		parent = null;
		absolutePath = null;
		Executor.run(() -> super.close());
		this.byteBufferInputStream = null;
	}

	/**
	 * An entry of a {@link ZipInputStream}. The {@link Attached} entries, returned during the iteration, can load their
	 * content only while they are the current entry, while the {@link Detached} entries can load it at any time.
	 */
	public static interface Entry extends IterableZipContainer.Entry {

		/**
		 * An entry returned during the iteration of a {@link ZipInputStream}: it can load its content only while it is
		 * the current entry of the stream, unless the content is already in the cache of the contents.
		 */
		static class Attached extends java.util.zip.ZipEntry implements Entry {
			private ZipInputStream zipInputStream;
			private String absolutePath;
			private String cleanedName;
			private Boolean archive;

			Attached(Entry.Attached e, ZipInputStream zIS) {
				super(e);
				this.zipInputStream = zIS;
			}

			Attached(String name, ZipInputStream zIS) {
				super(name);
				this.zipInputStream = zIS;
			}

			@Override
			public boolean isArchive() {
				if (archive != null) {
					return archive;
				}
				ByteBuffer content = toByteBuffer();
				return archive = content != null ? Streams.isArchive(content) : false;
			}

			@Override
			public IterableZipContainer getParentContainer() {
				return zipInputStream;
			}

			@Override
			public String getCleanedName() {
				if (cleanedName != null) {
					return cleanedName;
				}
				String cleanedName = super.getName();
				if (!cleanedName.startsWith("/")) {
					this.cleanedName = cleanedName;
				} else {
					if (!cleanedName.equals("/")) {
						this.cleanedName =  cleanedName.substring(1, cleanedName.length());
					} else {
						this.cleanedName = "";
					}
				}
				return this.cleanedName;
			}

			@Override
			public String getAbsolutePath() {
				if (absolutePath != null) {
					return absolutePath;
				}
				return absolutePath = Paths.clean(zipInputStream.getAbsolutePath() + "/" + getName());
			}

			/**
			 * Returns the size of the content of the entry: if the archive does not store it, the content is loaded to
			 * compute it.
			 *
			 * @return the size of the content
			 */
			@Override
			public long getSize() {
				long size = super.getSize();
				if (size < 0) {
					size = BufferHandler.limit(toByteBuffer());
				}
				return size;
			}

			private ByteBuffer loadContent() {
				return Cache.pathForContents.getOrUploadIfAbsent(
					getAbsolutePath(), () -> {
						if (zipInputStream.getCurrentZipEntry() != this) {
							org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("{} and his ZipInputStream are not aligned", Attached.class.getSimpleName());
						}
						try {
						    return Streams.toByteBuffer(zipInputStream, (int)super.getSize());
						} catch (Throwable exc) {
							ManagedLoggerRepository.logError(getClass()::getName, "Could not load content of {} of {}", exc, getName(), zipInputStream.getAbsolutePath());
							return null;
						}
					}
				);

			}

			@Override
			public ByteBuffer toByteBuffer() {
				return loadContent();
			}

			/**
			 * Returns this entry as a {@link Detached} entry, which can load its content also after the iteration has
			 * moved on.
			 *
			 * @return the detached entry
			 */
			public IterableZipContainer.Entry convert() {
				return new Entry.Detached(
					this
				);
			}

			/**
			 * Writes the content of the entry, if it is a file, into a folder, at the relative path given by the name
			 * of the entry, creating the folders that contain it. An {@link java.io.IOException} is thrown even though
			 * it is not declared.
			 *
			 * @param folder the destination folder
			 */
			public void unzipToFolder(File folder) {
				File destinationFilePath = new File(folder.getAbsolutePath(), this.getName());
				int defaultBufferSize = BufferHandler.getDefaultBufferSize();
				destinationFilePath.getParentFile().mkdirs();
				if (!this.isDirectory()) {
					Executor.run(() -> {
						try (BufferedInputStream bis = new BufferedInputStream(this.toInputStream())) {
							int byteTransferred = 0;
							byte buffer[] = new byte[defaultBufferSize];
							try (
								FileOutputStream fos = FileOutputStream.create(destinationFilePath);
								BufferedOutputStream bos = new BufferedOutputStream(fos, defaultBufferSize)
							) {
								while ((byteTransferred = bis.read(buffer, 0, defaultBufferSize)) != -1) {
									bos.write(buffer, 0, byteTransferred);
								}
								bos.flush();
							}
						}
					});
				}
			}

			@Override
			public void close() {
				zipInputStream = null;
				absolutePath = null;
				cleanedName = null;
				archive = null;
			}
		}

		/**
		 * An entry that does not depend on the iteration of its stream: it keeps a copy of the container of its
		 * archive, with which it loads its content, by searching the entry, when the content is not in the cache of the
		 * contents.
		 */
		public static class Detached implements Entry {
			private String name;
			private String cleanedName;
			private String absolutePath;
			private IterableZipContainer zipInputStream;
			private Boolean archive;

			Detached(IterableZipContainer.Entry zipEntry) {
				this.name = zipEntry.getName();
				this.absolutePath = zipEntry.getAbsolutePath();
				this.zipInputStream = zipEntry.getParentContainer().duplicate();
			}

			@Override
			public boolean isArchive() {
				if (archive != null) {
					return archive;
				}
				ByteBuffer content = toByteBuffer();
				return archive = content != null ? Streams.isArchive(content) : false;
			}

			@Override
			public IterableZipContainer getParentContainer() {
				return zipInputStream.duplicate();
			}

			@Override
			public ByteBuffer toByteBuffer() {
				return Cache.pathForContents.getOrUploadIfAbsent(absolutePath, () -> {
					try (IterableZipContainer zipInputStream = getParentContainer()) {
						return zipInputStream.findFirstAndConvert((entry) ->
							entry.getName().equals(getName()), zEntry ->
							zEntry.toByteBuffer(), zEntry -> true
						);
					}
				});
			}

			@Override
			public String getCleanedName() {
				if (cleanedName != null) {
					return cleanedName;
				}
				String cleanedName = name;
				if (!cleanedName.startsWith("/")) {
					this.cleanedName = cleanedName;
				} else {
					if (!cleanedName.equals("/")) {
						this.cleanedName =  cleanedName.substring(1, cleanedName.length());
					} else {
						this.cleanedName = "";
					}
				}
				return this.cleanedName;
			}

			@Override
			public String getName() {
				return name;
			}
			@Override
			public String getAbsolutePath() {
				return absolutePath;
			}

			@Override
			public boolean isDirectory() {
				return name.endsWith("/");
			}

			/**
			 * Releases the entry and closes its copy of the container.
			 */
			@Override
			public void close() {
				name = null;
				archive = null;
				cleanedName = null;
				absolutePath = null;
				zipInputStream.close();
				zipInputStream = null;
			}
		}
	}
}