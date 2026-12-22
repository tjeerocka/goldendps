package com.goldendps.model;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The data files that ship inside the plugin (src/main/resources/com/goldendps), made by tools/make_npc_stats.py. */
final class DataFile
{
	private DataFile()
	{
	}

	static List<String> lines(String file) throws IOException
	{
		try (InputStream in = DataFile.class.getResourceAsStream("/com/goldendps/" + file))
		{
			if (in == null)
			{
				throw new IOException(file + " is missing");
			}
			BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			return reader.lines().collect(Collectors.toList());
		}
	}

	/** The tab-separated cells of each line, without empty lines and # comments. */
	static List<String[]> rows(List<String> lines)
	{
		List<String[]> rows = new ArrayList<>();
		for (String line : lines)
		{
			if (!line.isEmpty() && !line.startsWith("#"))
			{
				rows.add(line.split("\t", -1));
			}
		}
		return rows;
	}
}
