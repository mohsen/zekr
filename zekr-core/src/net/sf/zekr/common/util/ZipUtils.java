/*
 *               In the name of Allah
 * This file is part of The Zekr Project. Use is subject to
 * license terms.
 *
 * Author:         Mohsen Saboorian
 * Start Date:     Mar 12, 2006
 */
package net.sf.zekr.common.util;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class ZipUtils {
	private static final long MAX_EXTRACTED_BYTES = 8L * 1024 * 1024 * 1024;
	private static final int MAX_ENTRIES = 20000;

	@FunctionalInterface
	public interface PackValidator {
		void validate(Path extracted) throws Exception;
	}

	/** Extracts and validates a pack before replacing its top-level installation entries. */
	public static synchronized boolean install(File archive, String destination,
			IntallationProgressListener progress, PackValidator validator) throws Exception {
		Path dest = Path.of(destination).toAbsolutePath().normalize();
		Files.createDirectories(dest);
		if (!dest.toRealPath().equals(dest)) {
			throw new IOException("Pack destination must not pass through a link: " + dest);
		}

		Path staging = Files.createTempDirectory(dest, ".zekr-import-");
		Path extracted = staging.resolve("pack");
		Path backup = staging.resolve("backup");
		boolean preserveBackup = false;
		try {
			Files.createDirectory(extracted);
			Files.createDirectory(backup);
			if (!extract(archive, extracted, progress)) {
				return false;
			}
			validator.validate(extracted);

			List<Path> published = new ArrayList<>();
			List<Path> saved = new ArrayList<>();
			try (var entries = Files.list(extracted)) {
				for (Path entry : entries.toList()) {
					Path name = entry.getFileName();
					Path target = dest.resolve(name);
					if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
						if (!target.toRealPath().equals(target)) {
							throw new IOException("Pack must not replace a link: " + target);
						}
						Files.move(target, backup.resolve(name));
						saved.add(name);
					}
					Files.move(entry, target);
					published.add(name);
				}
			} catch (IOException failure) {
				try {
					for (Path name : published) {
						Files.move(dest.resolve(name), extracted.resolve(name));
					}
					for (Path name : saved) {
						Files.move(backup.resolve(name), dest.resolve(name));
					}
				} catch (IOException rollbackFailure) {
					preserveBackup = true;
					failure.addSuppressed(rollbackFailure);
				}
				throw failure;
			}
			return true;
		} finally {
			if (!preserveBackup) {
				try {
					deleteStaging(staging);
				} catch (IOException cleanupFailure) {
					net.sf.zekr.engine.log.Logger.getLogger(ZipUtils.class).log(cleanupFailure);
				}
			}
		}
	}

	private static void deleteStaging(Path path) throws IOException {
		if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && path.equals(path.toRealPath())) {
			try (var children = Files.list(path)) {
				for (Path child : children.toList()) {
					deleteStaging(child);
				}
			}
		}
		Files.deleteIfExists(path);
	}

	private static boolean extract(File archive, Path root, IntallationProgressListener progress) throws IOException {
		try (ZipFile zip = new ZipFile(archive)) {
			if (zip.size() > MAX_ENTRIES) {
				throw new IOException("Pack contains too many entries");
			}
			if (progress != null) {
				progress.start(archive.length());
			}
			long written = 0;
			byte[] buffer = new byte[8192];
			var entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				Path target = entryPath(root, entry);
				if (entry.isDirectory()) {
					Files.createDirectories(target);
					continue;
				}
				if (progress != null && !progress.progress(Math.max(0, entry.getCompressedSize()))) {
					return false;
				}
				if (entry.getSize() > MAX_EXTRACTED_BYTES - written) {
					throw new IOException("Pack exceeds the extraction size limit");
				}
				Files.createDirectories(target.getParent());
				try (InputStream in = zip.getInputStream(entry);
						OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
					int count;
					while ((count = in.read(buffer)) != -1) {
						written += count;
						if (written > MAX_EXTRACTED_BYTES) {
							throw new IOException("Pack exceeds the extraction size limit");
						}
						out.write(buffer, 0, count);
					}
				}
			}
		}
		return true;
	}

	private static Path entryPath(Path root, ZipEntry entry) throws IOException {
		String name = entry.getName();
		if (entry.isDirectory()) {
			name = name.substring(0, name.length() - 1);
		}
		Path target = root;
		for (String part : name.split("/", -1)) {
			if (part.isEmpty() || part.endsWith(".") || part.endsWith(" ")
					|| part.matches(".*[\\\\:<>\"|?*\\p{Cntrl}].*")
					|| part.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9\u00b9\u00b2\u00b3]|LPT[1-9\u00b9\u00b2\u00b3])(?:\\..*)?")) {
				throw new IOException("Invalid path in pack: " + entry.getName());
			}
			target = target.resolve(part);
		}
		return target;
	}

	public static void closeQuietly(ZipFile zipFile) {
		try {
			zipFile.close();
		} catch (Exception e) {
		}
	}
}
