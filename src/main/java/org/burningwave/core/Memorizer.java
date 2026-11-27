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
package org.burningwave.core;

import static org.burningwave.core.assembler.StaticComponentContainer.FileSystemHelper;

import java.io.File;

/**
 * An object that keeps files in its own temporary folder, inside the main temporary folder of the
 * {@link org.burningwave.core.io.FileSystemHelper}.
 */
public interface Memorizer {

	/**
	 * Returns the name of the temporary folder of the object: by default the name of its class followed by {@code @}
	 * and its identity hash code in hexadecimal.
	 *
	 * @return the name of the temporary folder
	 */
	default public String getTemporaryFolderPrefix() {
		return getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(this));
	}

	/**
	 * Returns the temporary folder of the object, in the main temporary folder of the
	 * {@link org.burningwave.core.io.FileSystemHelper}, creating it if it does not exist.
	 *
	 * @return the temporary folder
	 */
	default public File getOrCreateTemporaryFolder() {
		//Register main temporary folder for deleting on FileSystemHelper closing
		return FileSystemHelper.getOrCreateTemporaryFolder(getTemporaryFolderPrefix());
	}

	/**
	 * Returns a folder in the temporary folder of the object, creating it if it does not exist.
	 *
	 * @param folderName the name of the folder
	 * @return the folder
	 */
	default public File getOrCreateTemporaryFolder(String folderName) {
		return FileSystemHelper.getOrCreateTemporaryFolder(getOrCreateTemporaryFolder().getName() + "/" + folderName);
	}

}