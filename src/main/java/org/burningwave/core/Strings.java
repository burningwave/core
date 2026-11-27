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

import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.burningwave.core.assembler.StaticComponentContainer;
import org.burningwave.core.function.Executor;

/**
 * Utility methods for strings, such as replacing the {@code {}} placeholders of a message with values. The component is
 * supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#Strings}.
 */
public class Strings {

	/**
	 * The pattern that finds the placeholders such as {@code ${name}}: its first group is the name of the placeholder.
	 */
	public final Pattern PLACE_HOLDER_NAME_EXTRACTOR_PATTERN = Pattern.compile("\\$\\{([\\w\\d\\.\\:\\-]*)\\}");
	/**
	 * The pattern that finds the placeholders such as {@code ${name}}: its first group is the whole placeholder.
	 */
	public final Pattern PLACE_HOLDER_EXTRACTOR_PATTERN = Pattern.compile("(\\$\\{[\\w\\d\\.\\:\\-]*\\})");

	private Strings() {}

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Strings}.
	 *
	 * @return the new component
	 */
	public static Strings create() {
		return new Strings();
	}

	/**
	 * Returns a string with its first character in upper case.
	 *
	 * @param value the string, which must not be empty
	 * @return the string with the first character in upper case
	 */
	public String capitalizeFirstCharacter(String value) {
		return Character.toString(value.charAt(0)).toUpperCase()
		+ value.substring(1, value.length());
	}

	/**
	 * Tells whether a string is {@code null}, empty or made only of white spaces.
	 *
	 * @param str the string
	 * @return {@code true} if the string is blank
	 */
	public boolean isBlank(String str) {
		int strLen;
		if ((str == null) || ((strLen = str.length()) == 0)) {
			return true;
		}
		for (int i = 0; i < strLen; ++i) {
			if (!(Character.isWhitespace(str.charAt(i)))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Tells whether a string contains characters other than white spaces.
	 *
	 * @param str the string
	 * @return {@code true} if the string is not blank
	 */
	public boolean isNotBlank(String str) {
		return (!(isBlank(str)));
	}


	/**
	 * Tells whether a string is {@code null} or empty.
	 *
	 * @param str the string
	 * @return {@code true} if the string is empty
	 */
	public boolean isEmpty(String str) {
		return ((str == null) || (str.length() == 0));
	}

	/**
	 * Tells whether a string is neither {@code null} nor empty.
	 *
	 * @param str the string
	 * @return {@code true} if the string is not empty
	 */
	public boolean isNotEmpty(String str) {
		return (!(isEmpty(str)));
	}


	/**
	 * Tells whether a string contains a character.
	 *
	 * @param str the string, which can be {@code null}
	 * @param searchChar the character
	 * @return {@code true} if the string contains the character
	 */
	public boolean contains(String str, char searchChar) {
		if (isEmpty(str)) {
			return false;
		}
		return (str.indexOf(searchChar) >= 0);
	}


	/**
	 * Removes some characters from the start and from the end of a string.
	 *
	 * @param str the string, which can be {@code null}
	 * @param stripChars the characters to remove, or {@code null} to remove the white spaces
	 * @return the stripped string
	 */
	public String strip(String str, String stripChars) {
		if (isEmpty(str)) {
			return str;
		}
		str = stripStart(str, stripChars);
		return stripEnd(str, stripChars);
	}


	/**
	 * Removes some characters from the start of a string.
	 *
	 * @param str the string, which can be {@code null}
	 * @param stripChars the characters to remove, or {@code null} to remove the white spaces
	 * @return the stripped string
	 */
	public String stripStart(String str, String stripChars) {
		int strLen;
		if ((str == null) || ((strLen = str.length()) == 0)) {
			return str;
		}
		int start = 0;
		if (stripChars == null) {
			while ((start != strLen) && Character.isWhitespace(str.charAt(start))) {
				start++;
			}
		} else if (stripChars.length() == 0) {
			return str;
		} else {
			while ((start != strLen)
					&& (stripChars.indexOf(str.charAt(start)) != -1)) {
				start++;
			}
		}
		return str.substring(start);
	}

	/**
	 * Removes some characters from the end of a string.
	 *
	 * @param str the string, which can be {@code null}
	 * @param stripChars the characters to remove, or {@code null} to remove the white spaces
	 * @return the stripped string
	 */
	public String stripEnd(String str, String stripChars) {
		int end;
		if ((str == null) || ((end = str.length()) == 0)) {
			return str;
		}

		if (stripChars == null) {
			while ((end != 0) && Character.isWhitespace(str.charAt(end - 1))) {
				end--;
			}
		} else if (stripChars.length() == 0) {
			return str;
		} else {
			while ((end != 0) && (stripChars.indexOf(str.charAt(end - 1)) != -1)) {
				end--;
			}
		}
		return str.substring(0, end);
	}
	/**
	 * Returns a string with its first character in lower case.
	 *
	 * @param string the string, which must not be empty
	 * @return the string with the first character in lower case
	 */
	public String lowerCaseFirstCharacter(String string) {
		return Character.toLowerCase(string.charAt(0)) + string.substring(1);
	}

	/**
	 * Replaces in a text all the occurrences of the keys of a map, such as the placeholders like {@code ${name}}, with
	 * their values: the keys are used as regular expressions in which the dollars and the braces are literal
	 * characters, and the values as replacement strings, as {@link String#replaceAll(String, String)} does.
	 *
	 * @param text the text
	 * @param params the keys and their values
	 * @return the text with the replacements
	 */
	public String replace(String text, Map<String, String> params) {
		AtomicReference<String> template = new AtomicReference<>(text);
		params.forEach((key, value) ->
			template.set(
				template.get().replaceAll(
					key.replaceAll("\\$", "\\\\\\$")
					.replaceAll("\\{", "\\\\\\{")
					.replaceAll("\\}", "\\\\\\}"),
					value
				)
			)
		);
		return template.get();
	}


	/**
	 * Finds all the matches of a pattern in a text and returns the values of their groups.
	 *
	 * @param pattern the pattern
	 * @param target the text
	 * @return the values of the groups of all the matches, in the order of the matches, by group number
	 */
	public Map<Integer, List<String>> extractAllGroups(Pattern pattern, String target) {
		Matcher matcher = pattern.matcher(target);
		Map<Integer, List<String>> found = new LinkedHashMap<>();
		while (matcher.find()) {
			for (int i = 1; i <= matcher.groupCount(); i++) {
				try {
					List<String> foundString = null;
					if ((foundString = found.get(i)) == null) {
						foundString = new ArrayList<>();
						found.put(i, foundString);
					}
					foundString.add(matcher.group(i));
				} catch (IndexOutOfBoundsException exc) {
					ManagedLoggerRepository.logInfo(getClass()::getName, "group " + i + " not found on string \"" + target + "\" using pattern " + pattern.pattern());
				}
			}
		}
		return found;
	}

	/**
	 * Replaces the {@code {}} placeholders of a message, in order, with the string representations of the arguments: a
	 * {@code null} argument becomes {@code null}, and the placeholders without an argument are left as they are.
	 *
	 * @param message the message
	 * @param arguments the values of the placeholders
	 * @return the message with the values
	 */
	public String compile(String message, Object... arguments) {
		for (Object obj : arguments) {
			message = message.replaceFirst("\\{\\}", Objects.isNull(obj) ? "null" : clear(obj.toString()));
		}
		return message;
	}

	private String clear(String text) {
		return text
		.replace("\\", "\\\\\\")
		.replace("{", "\\{")
		.replace("}", "\\}")
		.replace("(", "\\(")
		.replace(")", "\\)")
		.replace(".", "\\.")
		.replace("$", "\\$");
	}

    /**
     * Returns the frames of a stack trace as a text in which each frame is on a new line, preceded by a tab and by
     * {@code at}.
     *
     * @param stackTrace the frames
     * @return the text, or an empty string if there are no frames
     */
    public String from(StackTraceElement[] stackTrace) {
        return from(stackTrace, '\t', 1);
    }

    /**
     * Returns the frames of a stack trace as a text in which each frame is on a new line, preceded by a number of tabs
     * and by {@code at}.
     *
     * @param stackTrace the frames
     * @param marginCount the number of tabs
     * @return the text, or an empty string if there are no frames
     */
    public String from(StackTraceElement[] stackTrace, int marginCount) {
        return from(stackTrace, '\t', marginCount);
    }

    /**
     * Returns the frames of a stack trace as a text in which each frame is on a new line, preceded by a margin and by
     * {@code at}.
     *
     * @param stackTrace the frames
     * @param marginChar the character of the margin
     * @param marginCount the number of characters of the margin
     * @return the text, or an empty string if there are no frames
     */
    public String from(StackTraceElement[] stackTrace, char marginChar, int marginCount) {
    	return from(Arrays.asList(stackTrace), marginChar, marginCount);
    }

    /**
     * Returns the frames of a stack trace as a text in which each frame is on a new line, preceded by a tab and by
     * {@code at}.
     *
     * @param stackTrace the frames
     * @return the text, or an empty string if there are no frames
     */
    public String from(List<StackTraceElement> stackTrace) {
    	return from(stackTrace, '\t', 1);
    }

    /**
     * Returns the frames of a stack trace as a text in which each frame is on a new line, preceded by a number of tabs
     * and by {@code at}.
     *
     * @param stackTrace the frames
     * @param marginCount the number of tabs
     * @return the text, or an empty string if there are no frames
     */
    public String from(List<StackTraceElement> stackTrace, int marginCount) {
    	return from(stackTrace, '\t', marginCount);
    }

    /**
     * Returns the frames of a stack trace as a text in which each frame is on a new line, preceded by a margin and by
     * {@code at}.
     *
     * @param stackTrace the frames
     * @param marginChar the character of the margin
     * @param marginCount the number of characters of the margin
     * @return the text, or an empty string if there are no frames
     */
    public String from(List<StackTraceElement> stackTrace, char marginChar, int marginCount) {
    	if (stackTrace.isEmpty()) {
    		return "";
    	}
    	String margin = new String(new char[marginCount]).replace('\0', marginChar);
    	return "\n" + margin + "at " + String.join("\n" + margin + "at ", stackTrace.stream().map(sTE -> sTE.toString()).collect(Collectors.toList()));
    }

	/**
	 * Returns the string representation of an exception followed by a colon and by its message.
	 *
	 * @param exc the exception
	 * @return the text
	 */
	public String formatMessage(Throwable exc) {
		return exc.toString() + ": " + exc.getMessage();
	}

	/**
	 * Utility methods for paths, such as their cleaning and the conversion of the paths of the URLs into absolute
	 * paths. The component is supplied by {@link org.burningwave.core.assembler.StaticComponentContainer#Paths}.
	 */
	public static class Paths {
		Function<String, String> pathCleaner;
		Function<String, String> uRLPathConverter;

		private Paths() {
			if (isWindowsOS()) {
				pathCleaner = (path) -> {
					path = path.replace("\\", "/");
					if (path.startsWith("/")) {
						path = path.substring(1);
					}
					if (path.endsWith("/")) {
						path = path.substring(0, path.length() - 1);
					}
					return path.replaceAll("\\/{2,}", "/");
				};
				uRLPathConverter = this::convertURLPathToAbsolutePath0;
			} else {
				pathCleaner = (path) -> {
					path = path.replace("\\", "/").replaceAll("\\/{2,}", "/");
					if (path.endsWith("/") && (path.length() > 1)) {
						path = path.substring(0, path.length() - 1);
					}
					return path;
				};
				uRLPathConverter = this::convertURLPathToAbsolutePath1;
			}
		}

		private boolean isWindowsOS() {
			return StaticComponentContainer.SystemProperties.get("os.name", "generic").toLowerCase().contains("windows");
		}

		/**
		 * Creates the component. Usually it is not called directly: the component is supplied by
		 * {@link org.burningwave.core.assembler.StaticComponentContainer#Paths}.
		 *
		 * @return the new component
		 */
		public static Paths create() {
			return new Paths();
		}

		/**
		 * Cleans a path: the backslashes become slashes, the repeated slashes become one and the final slash is
		 * removed, unless the path is the root; on Windows the initial slash is removed too.
		 *
		 * @param path the path
		 * @return the cleaned path
		 */
		public String clean(String path) {
			return pathCleaner.apply(path);
		}

		/**
		 * Converts an absolute path into a name without separators, in which each element is in square brackets, as in
		 * {@code [C][libs]app.jar} for {@code C:/libs/app.jar}: it is used to name the copies of the files in the
		 * temporary folders.
		 *
		 * @param absolutePath the absolute path
		 * @param isFolder {@code true} if the path is a folder, whose last element is also in square brackets
		 * @return the name
		 */
		public String toSquaredPath(String absolutePath, boolean isFolder) {
			String squaredPath = null;
			String root = absolutePath.indexOf("/") > 0?
				absolutePath.substring(0, absolutePath.indexOf(":")) :
				"root";
			if (absolutePath.chars().filter(ch -> ch == '/').count() > 1) {
				if (isFolder) {
					squaredPath = absolutePath.substring(absolutePath.indexOf("/")).replaceFirst("\\/", "\\[").replace("/", "][") + "]";
				} else {
					squaredPath = absolutePath.substring(absolutePath.indexOf("/")).replaceFirst("\\/", "\\[").replace("/", "][");
					squaredPath = squaredPath.substring(0, squaredPath.lastIndexOf("][") + 1) + squaredPath.substring(squaredPath.lastIndexOf("][") +2);
				}
			} else {
				squaredPath = absolutePath.substring(absolutePath.indexOf("/") + 1);
				if (isFolder) {
					squaredPath = "[" + squaredPath + "]";
				}
			}
			return "[" + root + "]" + squaredPath;
		}

		/**
		 * Returns the absolute path, without the {@code .} and {@code ..} elements, of a path, cleaned as
		 * {@link #clean(String)} does: a root path is only cleaned.
		 *
		 * @param path the path
		 * @return the normalized absolute path
		 */
		public String toNormalizedCleanedAbsolutePath(String path) {
			path = clean(path);
			if (path.chars().filter(ch -> ch == '/').count() == 0 || path.equals("/")) {
				return path;
			}
			return clean(java.nio.file.Paths.get(path).normalize().toAbsolutePath().toString());
		}

		/**
		 * Tells whether a path, once cleaned, is a root: it contains no slash or it is a single slash.
		 *
		 * @param path the path
		 * @return {@code true} if the path is a root
		 */
		public boolean isRoot(String path) {
			path = clean(path);
			return path.chars().filter(ch -> ch == '/').count() == 0 || path.equals("/");
		}

		/**
		 * Returns the extension of the last element of a path.
		 *
		 * @param path the path
		 * @return the extension, or {@code null} if the path ends with a slash, contains no slash, or its last element
		 * has no dot
		 */
		public String getExtension(String path) {
			if (path.endsWith("/")) {
				return null;
			}
			if (path.contains("/")) {
				String name = path.substring(path.lastIndexOf("/") + 1);
				if (name.contains(".")) {
					return name.substring(name.lastIndexOf(".") + 1);
				}
				return null;
			}
			return null;
		}

		/**
		 * Converts the path of a URL into an absolute path: it decodes it from UTF-8, removes the {@code jar:},
		 * {@code zip:} and {@code file:} prefixes and the {@code !} that follow the archives; on Windows it also
		 * removes the initial and the final slashes.
		 *
		 * @param inputURLPath the path of the URL
		 * @return the absolute path
		 */
		public String convertURLPathToAbsolutePath(String inputURLPath) {
			return uRLPathConverter.apply(inputURLPath);
		}

		private String convertURLPathToAbsolutePath0(String inputURLPath) {
			String absolutePath = Executor.get(() ->
				URLDecoder.decode(
					inputURLPath, StandardCharsets.UTF_8.name()
				)
			);
			absolutePath = removeInitialPathElements(absolutePath,
				"jar:",
				"zip:",
				"file:",
				//Patch for tomcat 7
				"!"
			);

			while (absolutePath.startsWith("/")) {
				absolutePath = absolutePath.substring(1);
			}

			absolutePath = absolutePath.replaceAll("\\.(.*?)!\\/", "\\.$1\\/");

			if (absolutePath.endsWith("/")) {
				absolutePath = absolutePath.substring(0, absolutePath.length() - 1);
			}

			return absolutePath;
		}

		private String convertURLPathToAbsolutePath1(String inputURLPath) {
			String absolutePath = Executor.get(() ->
				URLDecoder.decode(
					inputURLPath, StandardCharsets.UTF_8.name()
				)
			);
			absolutePath = removeInitialPathElements(absolutePath,
				"jar:",
				"zip:",
				"file:",
				//Patch for tomcat 7
				"!"
			);

			absolutePath = absolutePath.replaceAll("\\.(.*?)!\\/", "\\.$1\\/");
			return absolutePath;
		}

		/**
		 * Removes some prefixes from a path: each of them, in order, is removed if the path starts with it at that
		 * moment.
		 *
		 * @param path the path
		 * @param toRemove the prefixes
		 * @return the path without the prefixes
		 */
		public String removeInitialPathElements(String path, String... toRemove) {
			if ((toRemove != null) && (toRemove.length > 0)) {
				for (String element : toRemove) {
					if (path.startsWith(element)) {
						path = path.substring(
							path.indexOf(element) + element.length(),
							path.length());
					}
				}
			}
			return path;
		}
	}


	/**
	 * Tells whether two strings are equal, considering {@code null} and empty strings equal.
	 *
	 * @param string1 the first string
	 * @param string2 the second string
	 * @return {@code true} if the strings are equal
	 */
	public boolean areEquals(String string1, String string2) {
		return (isEmpty(string1) && isEmpty(string2)) ||
			(isNotEmpty(string1) && isNotEmpty(string2) && string1.equals(string2));
	}

	/**
	 * Escapes the dollars, the dots and the braces of a placeholder such as {@code ${name}}, so that it can be used in
	 * a regular expression.
	 *
	 * @param value the placeholder
	 * @return the escaped placeholder
	 */
	public String placeHolderToRegEx(String value) {
		return value.replace("$", "\\$").replace(".", "\\.").replace("{", "\\{").replace("}", "\\}");
	}

}
