/*
 * This file is part of the L2ClientDat project.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.l2jmobius.cli;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.logging.LogManager;

import org.l2jmobius.L2ClientDat;
import org.l2jmobius.actions.ActionTask;
import org.l2jmobius.actions.MassRecryptor;
import org.l2jmobius.actions.MassTxtPacker;
import org.l2jmobius.actions.MassTxtUnpacker;
import org.l2jmobius.actions.OpenDat;
import org.l2jmobius.actions.TaskHost;
import org.l2jmobius.clientcryptor.DatFile;
import org.l2jmobius.clientcryptor.crypt.DatCrypter;
import org.l2jmobius.config.ConfigDebug;
import org.l2jmobius.config.ConfigWindow;
import org.l2jmobius.data.GameDataName;
import org.l2jmobius.util.Util;
import org.l2jmobius.xml.CryptVersionParser;
import org.l2jmobius.xml.Descriptor;
import org.l2jmobius.xml.DescriptorParser;
import org.l2jmobius.xml.DescriptorWriter;

/**
 * Headless entry point for L2ClientDat -- runs the same decrypt/parse/encrypt pipeline as the
 * Swing UI ({@link L2ClientDat}), but driven from the command line instead of button clicks and
 * {@code JFileChooser} dialogs. Run without arguments (or with {@code help}) for usage.
 */
public class L2ClientDatCli
{
	public static void main(String[] args) throws Exception
	{
		if ((args.length == 0) || isHelp(args[0]))
		{
			printUsage();
			System.exit((args.length == 0) ? 1 : 0);
			return;
		}

		final File logFolder = new File(".", "log");
		logFolder.mkdir();

		try (InputStream is = new FileInputStream(new File("./config/log.cfg")))
		{
			LogManager.getLogManager().readConfiguration(is);
		}
		catch (Exception e)
		{
			e.printStackTrace();
		}

		L2ClientDat.DEV_MODE = Util.contains(args, "-dev");

		ConfigWindow.load();
		ConfigDebug.load();
		CryptVersionParser.getInstance().parse();
		DescriptorParser.getInstance().parse();

		final String command = args[0];
		final Map<String, String> options = parseOptions(args, 1);

		int exitCode;
		try
		{
			switch (command.toLowerCase())
			{
				case "unpack-all":
					exitCode = unpackAll(options);
					break;
				case "pack-all":
					exitCode = packAll(options);
					break;
				case "patch-all":
					exitCode = patchAll(options);
					break;
				case "decode":
					exitCode = decode(options);
					break;
				case "encode":
					exitCode = encode(options);
					break;
				case "list-chronicles":
					exitCode = listChronicles();
					break;
				case "list-encryptors":
					exitCode = listEncryptors();
					break;
				default:
					System.err.println("Unknown command '" + command + "'.");
					printUsage();
					exitCode = 1;
			}
		}
		catch (IllegalArgumentException e)
		{
			System.err.println(e.getMessage());
			exitCode = 1;
		}
		catch (Exception e)
		{
			e.printStackTrace();
			exitCode = 1;
		}

		System.exit(exitCode);
	}

	private static boolean isHelp(String arg)
	{
		return "help".equalsIgnoreCase(arg) || "-h".equals(arg) || "--help".equals(arg);
	}

	private static int unpackAll(Map<String, String> options) throws Exception
	{
		final String chronicle = require(options, "chronicle", "unpack-all");
		final String dir = require(options, "dir", "unpack-all");
		return runAndWait(new MassTxtUnpacker(new CliTaskHost(), chronicle, dir));
	}

	private static int packAll(Map<String, String> options) throws Exception
	{
		final String chronicle = require(options, "chronicle", "pack-all");
		final String dir = require(options, "dir", "pack-all");
		final String encryptName = require(options, "encrypt", "pack-all");
		if (CryptVersionParser.getInstance().getEncryptKey(encryptName) == null)
		{
			System.err.println("Unknown encryptor '" + encryptName + "'. Run 'list-encryptors' to see valid names.");
			return 1;
		}

		ConfigWindow.CURRENT_ENCRYPT = encryptName;
		return runAndWait(new MassTxtPacker(new CliTaskHost(), chronicle, dir));
	}

	private static int patchAll(Map<String, String> options) throws Exception
	{
		final String dir = require(options, "dir", "patch-all");
		final String encryptName = require(options, "encrypt", "patch-all");
		if (CryptVersionParser.getInstance().getEncryptKey(encryptName) == null)
		{
			System.err.println("Unknown encryptor '" + encryptName + "'. Run 'list-encryptors' to see valid names.");
			return 1;
		}

		ConfigWindow.CURRENT_ENCRYPT = encryptName;
		return runAndWait(new MassRecryptor(new CliTaskHost(), dir));
	}

	private static int decode(Map<String, String> options) throws Exception
	{
		final String chronicle = require(options, "chronicle", "decode");
		final String inPath = require(options, "in", "decode");
		final String outPath = options.get("out");

		final File file = new File(inPath);
		final String text = OpenDat.start(new CliActionTask(new CliTaskHost()), 100.0, chronicle, file, false);
		if (text == null)
		{
			System.err.println("Could not decode '" + inPath + "'. See the log above for details.");
			return 1;
		}

		if (outPath == null)
		{
			System.out.print(text);
			return 0;
		}

		final String charset = file.getName().toLowerCase().endsWith(".htm") ? "UTF-16" : "UTF-8";
		Files.write(Paths.get(outPath), text.getBytes(charset));
		System.out.println("Wrote " + outPath);
		return 0;
	}

	private static int encode(Map<String, String> options) throws Exception
	{
		final String chronicle = require(options, "chronicle", "encode");
		final String encryptName = require(options, "encrypt", "encode");
		final String inPath = require(options, "in", "encode");
		final String outPath = require(options, "out", "encode");

		final DatCrypter encrypter = CryptVersionParser.getInstance().getEncryptKey(encryptName);
		if (encrypter == null)
		{
			System.err.println("Unknown encryptor '" + encryptName + "'. Run 'list-encryptors' to see valid names.");
			return 1;
		}

		final File inFile = new File(inPath);
		final File outFile = new File(outPath);
		final boolean isHtm = outFile.getName().toLowerCase().endsWith(".htm");
		// .htm content round-trips through UTF-16 (BOM-aware), matching OpenDat.start()'s decode
		// side (new String(bytes, UTF_16)) -- everything else is UTF-8, like the rest of the tool.
		// Normalize to LF first, then expand to CRLF -- the GUI gets this for free from a JTextArea
		// DocumentFilter that forces \n on load; a plain file read has no such guarantee, so an
		// input that already has CRLF (eg. straight from decode --out) would otherwise become \r\r\n.
		final String data = new String(Files.readAllBytes(inFile.toPath()), isHtm ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8).replace("\r\n", "\n").replace("\n", "\r\n");

		byte[] buff;
		if (outFile.getName().endsWith(".dat") || outFile.getName().endsWith(".txt"))
		{
			final Descriptor desc = DescriptorParser.getInstance().findDescriptorForFile(chronicle, outFile.getName());
			if (desc == null)
			{
				System.err.println("No structure found for '" + outFile.getName() + "' under chronicle '" + chronicle + "'.");
				return 1;
			}

			buff = DescriptorWriter.parseData(new CliActionTask(new CliTaskHost()), 100.0, outFile, encrypter, desc, data, false);
			GameDataName.getInstance().checkAndUpdate(outFile.getParent(), encrypter);
		}
		else if (outFile.getName().endsWith(".ini"))
		{
			buff = data.getBytes();
		}
		else if (isHtm)
		{
			// Neither SaveDat nor MassTxtPacker has a matching branch for this -- both GUI actions
			// fall into their "Unknown file type" case for .htm, so there's no existing behavior to
			// mirror here beyond the decode direction's charset choice.
			buff = data.getBytes(StandardCharsets.UTF_16);
		}
		else
		{
			System.err.println("Unknown output file type: " + outFile.getName());
			return 1;
		}

		if (buff == null)
		{
			System.err.println("Nothing to write for '" + inPath + "'.");
			return 1;
		}

		if (ConfigDebug.ENCRYPT)
		{
			DatFile.encrypt(buff, outFile.getPath(), encrypter);
		}
		else
		{
			try (FileOutputStream os = new FileOutputStream(outFile, false))
			{
				os.write(buff);
			}
		}

		System.out.println("Wrote " + outPath);
		return 0;
	}

	private static int listChronicles()
	{
		final List<String> names = new ArrayList<>(DescriptorParser.getInstance().getChronicleNames());
		Collections.sort(names);
		names.forEach(System.out::println);
		return 0;
	}

	private static int listEncryptors()
	{
		System.out.println("Encrypt keys (--encrypt):");
		CryptVersionParser.getInstance().getEncryptKey().keySet().forEach(name -> System.out.println("  " + name));
		System.out.println("Decrypt keys (auto-detected, listed for reference):");
		CryptVersionParser.getInstance().getDecryptKeys().keySet().forEach(name -> System.out.println("  " + name));
		return 0;
	}

	private static int runAndWait(ActionTask task)
	{
		task.execute();
		try
		{
			task.get();
			return 0;
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			System.err.println("Interrupted.");
			return 1;
		}
		catch (ExecutionException e)
		{
			System.err.println("Task failed: " + e.getCause());
			return 1;
		}
	}

	private static Map<String, String> parseOptions(String[] args, int from)
	{
		final Map<String, String> options = new LinkedHashMap<>();
		for (int i = from; i < args.length; i++)
		{
			final String arg = args[i];
			if (arg.startsWith("--"))
			{
				final String value = ((i + 1) < args.length) ? args[++i] : null;
				options.put(arg.substring(2), value);
			}
		}
		return options;
	}

	private static String require(Map<String, String> options, String key, String command)
	{
		final String value = options.get(key);
		if ((value == null) || value.isEmpty())
		{
			throw new IllegalArgumentException("Missing required --" + key + " option for '" + command + "'. Run with 'help' for usage.");
		}
		return value;
	}

	private static void printUsage()
	{
		System.out.println("L2ClientDat CLI - L2jMobius Edition");
		System.out.println();
		System.out.println("Usage: L2ClientDatCli <command> [--option value ...] [-dev]");
		System.out.println();
		System.out.println("Commands:");
		System.out.println("  unpack-all   --chronicle <name> --dir <folder>");
		System.out.println("               Decrypt every .dat/.ini/.htm in <folder> into <folder>/unpacked.");
		System.out.println("  pack-all     --chronicle <name> --encrypt <keyName> --dir <folder>");
		System.out.println("               Encrypt every source file in <folder> into <folder>/packed.");
		System.out.println("  patch-all    --encrypt <keyName> --dir <folder>");
		System.out.println("               Re-encrypt every .dat in <folder> under a new key (originals backed up to <folder>/backup).");
		System.out.println("  decode       --chronicle <name> --in <file> [--out <file>]");
		System.out.println("               Decrypt and parse a single file. Prints to stdout unless --out is given.");
		System.out.println("  encode       --chronicle <name> --encrypt <keyName> --in <file> --out <file>");
		System.out.println("               Parse and encrypt a single .txt/.ini/.htm file back into its .dat/.ini/.htm form.");
		System.out.println("  list-chronicles");
		System.out.println("               List the chronicle/structure names accepted by --chronicle.");
		System.out.println("  list-encryptors");
		System.out.println("               List the encrypt/decrypt key names accepted by --encrypt.");
		System.out.println();
		System.out.println("Run from the directory containing config/ and data/ (same as L2ClientDat.bat).");
	}

	private static final class CliTaskHost implements TaskHost
	{
		@Override
		public void onStartTask()
		{
			// Nothing to do -- MassTxtUnpacker/MassTxtPacker/MassRecryptor already log their own start/summary lines.
		}

		@Override
		public void onProgressTask(int val)
		{
			System.out.println("Progress: " + val + "%");
		}

		@Override
		public void onStopTask()
		{
			// See onStartTask.
		}

		@Override
		public void onAbortTask()
		{
			// The CLI never cancels a running task.
		}
	}

	private static final class CliActionTask extends ActionTask
	{
		CliActionTask(TaskHost taskHost)
		{
			super(taskHost);
		}

		@Override
		protected void action()
		{
			// Unused: decode()/encode() drive OpenDat.start()/DescriptorWriter.parseData() synchronously
			// and only need this instance for its progress/cancellation bookkeeping, not doInBackground().
		}
	}
}
