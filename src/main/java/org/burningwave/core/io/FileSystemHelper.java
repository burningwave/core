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


import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Methods;
import static org.burningwave.core.assembler.StaticComponentContainer.Paths;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;
import static org.burningwave.core.assembler.StaticComponentContainer.ThreadHolder;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.Optional;
import java.util.UUID;

import org.burningwave.core.Closeable;
import org.burningwave.core.Component;
import org.burningwave.core.ManagedLogger;
import org.burningwave.core.assembler.StaticComponentContainer;
import org.burningwave.core.function.Executor;


/**
 * Manages the temporary files of the library and deletes files and folders. The temporary files are kept in the main
 * temporary folder of the helper, which is a subfolder, named after an id of the helper, of the folder
 * {@code Burningwave} in the temporary folder of the system. The component is supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#FileSystemHelper}.
 * <p>
 * When the main temporary folder is created, the helper starts a {@link Scavenger}, which periodically deletes the
 * folders left in the folder {@code Burningwave} by executions that have ended.
 */
public class FileSystemHelper implements Component {
	private String name;
	private File mainTemporaryFolder;
	private String id;
	private Scavenger scavenger;

	private FileSystemHelper(String name) {
		this.name = name;
		id = UUID.randomUUID().toString() + "_" + System.currentTimeMillis();
	}

	/**
	 * Creates a helper. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#FileSystemHelper}.
	 *
	 * @param name the name of the helper, used in the name of the thread of its scavenger; it can be {@code null}
	 * @return the new helper
	 */
	public static FileSystemHelper create(String name) {
		return new FileSystemHelper(name);
	}

	/**
	 * Deletes the whole content of the folder {@code Burningwave} in the temporary folder of the system, the main
	 * temporary folders of the other helpers included.
	 */
	public void clearBurningwaveTemporaryFolder() {
		delete(Arrays.asList(getOrCreateBurningwaveTemporaryFolder().listFiles()));
	}

	/**
	 * Deletes the main temporary folder of this helper, if it has been created.
	 */
	public void clearMainTemporaryFolder() {
		if (this.mainTemporaryFolder != null) {
			synchronized(this) {
				File mainTemporaryFolder = this.mainTemporaryFolder;
				if (mainTemporaryFolder != null) {
					delete(mainTemporaryFolder);
				}
			}
		}
	}

	/**
	 * Returns the folder {@code Burningwave} in the temporary folder of the system, which contains the main temporary
	 * folders of the helpers, creating the main temporary folder of this helper if it does not exist.
	 *
	 * @return the folder {@code Burningwave}
	 */
	public File getOrCreateBurningwaveTemporaryFolder() {
		return getOrCreateMainTemporaryFolder().getParentFile();
	}

	/**
	 * Returns the main temporary folder of this helper, creating it if it does not exist. The first time that the
	 * folder is created, the helper starts its {@link Scavenger}.
	 *
	 * @return the main temporary folder
	 */
	public File getOrCreateMainTemporaryFolder() {
		if (mainTemporaryFolder != null && mainTemporaryFolder.exists()) {
			return mainTemporaryFolder;
		}
		synchronized(this) {
			if (mainTemporaryFolder != null && mainTemporaryFolder.exists()) {
				return mainTemporaryFolder;
			}
			if (mainTemporaryFolder != null && !mainTemporaryFolder.exists()) {
				mainTemporaryFolder.mkdirs();
				return mainTemporaryFolder;
			}
			mainTemporaryFolder = Executor.get(() -> {
				File toDelete = File.createTempFile("_BW_TEMP_", "_temp");
				File tempFolder = toDelete.getParentFile();
				File folder = new File(tempFolder.getAbsolutePath() + "/" + "Burningwave" +"/"+id);
				if (!folder.exists()) {
					folder.mkdirs();
					folder.deleteOnExit();
				}
				toDelete.delete();
				return folder;
			});
			startSweeping();
			return mainTemporaryFolder;
		}
	}

	/**
	 * Returns the ping file of this helper, creating it if it does not exist: it is in the folder {@code Burningwave},
	 * it is named after the id of the helper, and the {@link Scavenger} writes in it the time of its last run, which
	 * shows to the other executions that this one is alive.
	 *
	 * @return the ping file
	 */
	public File getOrCreatePingFile() {
		File pingFile = new File(Paths.clean(getOrCreateBurningwaveTemporaryFolder() .getAbsolutePath() + "/" + id + ".ping"));
		if (!pingFile.exists()) {
			Executor.run(() -> pingFile.createNewFile());
			pingFile.deleteOnExit();
		}
		return pingFile;
	}

	/**
	 * Creates a folder in the main temporary folder. If an item with that name exists, it is deleted first, but only if
	 * it is a file or an empty folder.
	 *
	 * @param folderName the name of the folder
	 * @return the folder
	 */
	public File createTemporaryFolder(String folderName) {
		return Executor.get(() -> {
			File tempFolder = new File(getOrCreateMainTemporaryFolder().getAbsolutePath() + "/" + folderName);
			if (tempFolder.exists()) {
				tempFolder.delete();
			}
			tempFolder.mkdirs();
			return tempFolder;
		});
	}

	/**
	 * Returns a folder in the main temporary folder, creating it if it does not exist.
	 *
	 * @param folderName the name of the folder
	 * @return the folder
	 */
	@Override
	public File getOrCreateTemporaryFolder(String folderName) {
		return Executor.get(() -> {
			File tempFolder = new File(getOrCreateMainTemporaryFolder().getAbsolutePath() + "/" + folderName);
			if (!tempFolder.exists()) {
				tempFolder.mkdirs();
			}
			return tempFolder;
		});
	}

	/**
	 * Deletes the files and the folders, with their content, that exist.
	 *
	 * @param files the files and folders to delete; it can be {@code null}
	 */
	public void delete(Collection<File> files) {
		if (files != null) {
			Iterator<File> itr = files.iterator();
			while(itr.hasNext()) {
				File file = itr.next();
				if (file.exists()) {
					delete(file);
				}
			}
		}
	}

	/**
	 * Deletes a file or a folder with its content. The items that cannot be deleted are marked to be deleted when the
	 * virtual machine terminates.
	 *
	 * @param file the file or folder
	 * @return {@code true} if the file or folder has been deleted
	 */
	public boolean delete(File file) {
		if (file.isDirectory()) {
		    File[] files = file.listFiles();
		    if(files != null) { //some JVMs return null for empty dirs
		        for(File fsItem: files) {
		            delete(fsItem);
		        }
		    }
		}
		if (!file.delete()) {
    		file.deleteOnExit();
    		return false;
    	}
		return true;
	}

	/**
	 * Marks a file, or a folder with its content, to be deleted when the virtual machine terminates.
	 *
	 * @param file the file or folder
	 */
	public void deleteOnExit(File file) {
		if (file.isDirectory()) {
		    File[] files = file.listFiles();
		    if(files != null) { //some JVMs return null for empty dirs
		        for(File fsItem: files) {
		        	deleteOnExit(fsItem);
		        }
		    }
		}
		file.deleteOnExit();
	}

	/**
	 * Deletes the file, or the folder with its content, with the given absolute path, as {@link #delete(File)} does.
	 *
	 * @param absolutePath the absolute path of the file or folder
	 * @return {@code true} if the file or folder has been deleted
	 */
	public boolean delete(String absolutePath) {
		return delete(new File(absolutePath));
	}

	/**
	 * Marks the file, or the folder with its content, with the given absolute path to be deleted when the virtual
	 * machine terminates.
	 *
	 * @param absolutePath the absolute path of the file or folder
	 */
	public void deleteOnExit(String absolutePath) {
		deleteOnExit(new File(absolutePath));
	}

	/**
	 * Starts the {@link Scavenger} of this helper, creating it if it does not exist.
	 */
	public void startSweeping() {
		if (scavenger == null) {
			synchronized(this) {
				if (scavenger == null) {
					scavenger = new Scavenger(this, getTemporaryFileScavengerThreadName(), 3600000, 30000);
				}
			}
		}
		scavenger.start();
	}

	/**
	 * Stops the {@link Scavenger} of this helper, if it exists.
	 */
	public void stopSweeping() {
		if (scavenger != null) {
			scavenger.stop();
		}
	}

	private String getTemporaryFileScavengerThreadName() {
		return Optional.ofNullable(name).map(nm -> nm + " - ").orElseGet(() -> "") + "Temporary file scavenger";
	}


	/**
	 * Closes the helper: it closes its {@link Scavenger} and deletes its main temporary folder. The helper supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#FileSystemHelper} can be closed only by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer}: in any other case it throws an
	 * {@link Exception}, even though it does not declare it.
	 */
	@Override
	public void close() {
		if (this != StaticComponentContainer.FileSystemHelper ||
			Methods.retrieveExternalCallerInfo().getClassName().equals(StaticComponentContainer.class.getName())
		) {
			Scavenger scavenger = this.scavenger;
			if (scavenger != null) {
				scavenger.close();
			}
			synchronized(this) {
				if (id != null) {
					clearMainTemporaryFolder();
					this.scavenger = null;
					id = null;
					mainTemporaryFolder = null;
				}
			}
		} else {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException("Could not close singleton instance {}", this);
		}
	}

	/**
	 * The thread that keeps the folder {@code Burningwave} in the temporary folder of the system clean: every 30
	 * seconds it writes the current time in the ping file of its helper and, when it starts and then once an hour, it
	 * deletes the main temporary folders and the ping files of the other executions whose last ping, or creation if
	 * they have no ping file, is at least an hour old.
	 */
	public static class Scavenger implements ManagedLogger, Closeable {
		private String name;
		private FileSystemHelper fileSystemHelper;
		private long deletingInterval;
		private long waitInterval;
		private File burningwaveTemporaryFolder;
		long lastDeletionStartTime;

		private Scavenger(FileSystemHelper fileSystemHelper, String name, long deletingInterval, long waitInterval) {
			this.fileSystemHelper = fileSystemHelper;
			this.deletingInterval = deletingInterval;
			this.waitInterval = waitInterval;
			this.burningwaveTemporaryFolder = fileSystemHelper.getOrCreateBurningwaveTemporaryFolder();
			this.name = name;
		}

		/**
		 * Tells whether the thread of the scavenger is running.
		 *
		 * @return {@code true} if the thread of the scavenger is running
		 */
		public boolean isAlive() {
			return ThreadHolder.isAlive(name);
		}

		void pingAndDelete() {
			try {
				setPingTime(fileSystemHelper.getOrCreatePingFile().getAbsolutePath());
			} catch (Throwable exc) {
				ManagedLoggerRepository.logError(getClass()::getName, "Exception occurred while setting ping time on file " + fileSystemHelper.getOrCreatePingFile().getAbsolutePath());
				ManagedLoggerRepository.logError(getClass()::getName, exc.getMessage());
				ManagedLoggerRepository.logInfo(getClass()::getName, "Current execution id: {}", fileSystemHelper.id);
			}
			if (System.currentTimeMillis() - lastDeletionStartTime > deletingInterval) {
				lastDeletionStartTime = System.currentTimeMillis();
				for (File fileSystemItem : burningwaveTemporaryFolder.listFiles()) {
					try {
						if (!fileSystemItem.getName().equals(fileSystemHelper.getOrCreateMainTemporaryFolder().getName()) &&
							!fileSystemItem.getName().equals(fileSystemHelper.getOrCreatePingFile().getName())
						) {
							try {
								try {
									if (fileSystemItem.isDirectory()) {
										File pingFile = new File(
											burningwaveTemporaryFolder.getAbsolutePath() + "/" + fileSystemItem.getName() + ".ping"
										);
										long pingTime = getCreationTime(fileSystemItem.getName());
										if (pingFile.exists()) {
											pingTime = getOrSetPingTime(pingFile);
										}
										if (System.currentTimeMillis() - pingTime >= deletingInterval) {
											delete(fileSystemItem);
										}
									} else if (fileSystemItem.getName().endsWith("ping")) {
										long pingTime = getOrSetPingTime(fileSystemItem);
										if (System.currentTimeMillis() - pingTime >= deletingInterval) {
											delete(fileSystemItem);
										}
									}
								} catch (Throwable exc) {
									ManagedLoggerRepository.logWarn(getClass()::getName, "Exception occurred while cleaning temporary file system item '{}'", fileSystemItem.getAbsolutePath());
									if (fileSystemItem.getName().contains("null")) {
										ManagedLoggerRepository.logInfo(getClass()::getName, "Trying to force deleting of '{}'", fileSystemItem.getAbsolutePath());
										delete(fileSystemItem);
									} else {
										throw exc;
									}
								}
							} catch (Throwable exc) {
								ManagedLoggerRepository.logError(getClass()::getName, "Could not delete '{}' automatically, To avoid this error remove it manually", fileSystemItem.getAbsolutePath());
								ManagedLoggerRepository.logInfo(getClass()::getName, "Current execution id: {}", fileSystemHelper.id);
							}
						}
					} catch (Throwable exc) {
						if (fileSystemHelper != null) {
							ManagedLoggerRepository.logError(getClass()::getName, "Exception occurred", exc);
						}
					}
				}
			}
		}

		/**
		 * Starts the thread of the scavenger.
		 */
		public void start() {
			lastDeletionStartTime = -1;
			ThreadHolder.startLooping(name, true, Thread.MIN_PRIORITY, thread -> {
				pingAndDelete();
				org.burningwave.core.concurrent.Thread.waitFor(waitInterval);
			});
		}

		long getOrSetPingTime(File pingFile) throws IOException {
			long pingTime = -1;
			try {
				pingTime = getPingTime(pingFile);
			} catch (Throwable exc) {
				ManagedLoggerRepository.logError(getClass()::getName, "Exception occurred while getting ping time on file " + pingFile.getAbsolutePath());
				ManagedLoggerRepository.logError(getClass()::getName, exc.getMessage());
				ManagedLoggerRepository.logInfo(getClass()::getName, "Current execution id: {}", fileSystemHelper.id);
				pingTime = setPingTime(pingFile.getAbsolutePath());
				ManagedLoggerRepository.logInfo(getClass()::getName, "Ping time reset to {} for file {}", pingTime, pingFile.getAbsolutePath());
			}
			return pingTime;
		}

		long setPingTime(String absolutePath) throws IOException {
			long pingTime = System.currentTimeMillis();
			Files.write(
				java.nio.file.Paths.get(absolutePath),
				(String.valueOf(pingTime) + ";").getBytes(),
				StandardOpenOption.TRUNCATE_EXISTING
			);
			return getPingTime(new File(absolutePath));
		}

		Long getCreationTime(String resourceName) {
			return Long.valueOf(resourceName.split("_")[1]);
		}

		void delete(File resource) {
			fileSystemHelper.delete(resource.getAbsolutePath());
		}

		long getPingTime(File pingFile) throws IOException {
			long pingTime;
			try (InputStream pingFileAsInputStream = new FileInputStream(pingFile)) {
				StringBuffer content = Streams.getAsStringBuffer(pingFileAsInputStream);
				pingTime = Long.valueOf(content.toString().split(";")[0]);
			}
			return pingTime;
		}

		/**
		 * Stops the thread of the scavenger.
		 */
		public void stop() {
			ThreadHolder.stop(name);
		}

		/**
		 * Stops the thread of the scavenger and releases its resources.
		 */
		@Override
		public void close() {
			closeResources(() ->
					burningwaveTemporaryFolder == null,
				task -> {
					stop();
					burningwaveTemporaryFolder = null;
					fileSystemHelper = null;
				}
			);
		}

	}

}
