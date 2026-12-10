using System;
using System.Collections.Generic;
using System.IO;
using System.Text.Json;
using Godot;

namespace Tiniri;

public record ClientWarp(string Id, double X, double Y, double W, double H, string TargetZone);

public record TileDef(string Name, Color Color, bool Solid);

/// <summary>A shared map (../shared/maps/*.json) used for rendering and local movement prediction.</summary>
public class ClientMap
{
    public string Id = "";
    public string Name = "";
    public bool IsSafe;
    public int Width;
    public int Height;
    public int TileSize = 32;
    public string[] Rows = Array.Empty<string>();
    public Dictionary<char, TileDef> Legend = new();
    public List<ClientWarp> Warps = new();
    public double SpawnX;
    public double SpawnY;

    public bool IsSolid(int tx, int ty)
    {
        if (tx < 0 || ty < 0 || tx >= Width || ty >= Height) return true;
        return Legend.TryGetValue(Rows[ty][tx], out var def) && def.Solid;
    }

    /// <summary>Circle-vs-solid-tile test; identical to the server's rule.</summary>
    public bool Collides(double cx, double cy, double r)
    {
        int minX = (int)Math.Floor(cx - r), maxX = (int)Math.Floor(cx + r);
        int minY = (int)Math.Floor(cy - r), maxY = (int)Math.Floor(cy + r);
        for (int ty = minY; ty <= maxY; ty++)
        {
            for (int tx = minX; tx <= maxX; tx++)
            {
                if (!IsSolid(tx, ty)) continue;
                double nx = Math.Max(tx, Math.Min(cx, tx + 1.0));
                double ny = Math.Max(ty, Math.Min(cy, ty + 1.0));
                double dx = cx - nx, dy = cy - ny;
                if (dx * dx + dy * dy < r * r) return true;
            }
        }
        return false;
    }

    /// <summary>Locates the shared maps directory (dev checkout first, then next to the exported binary).</summary>
    public static string? FindMapsDir()
    {
        var candidates = new List<string>
        {
            Path.GetFullPath(Path.Combine(ProjectSettings.GlobalizePath("res://"), "..", "shared", "maps")),
            Path.GetFullPath(Path.Combine(OS.GetExecutablePath().GetBaseDir(), "shared", "maps")),
            Path.GetFullPath(Path.Combine(OS.GetExecutablePath().GetBaseDir(), "..", "shared", "maps")),
        };
        foreach (var dir in candidates)
        {
            if (Directory.Exists(dir)) return dir;
        }
        return null;
    }

    public static ClientMap? Load(string zoneId)
    {
        var dir = FindMapsDir();
        if (dir == null)
        {
            GD.PushError("shared/maps directory not found");
            return null;
        }
        var file = Path.Combine(dir, zoneId + ".json");
        if (!File.Exists(file))
        {
            GD.PushError($"Map not found: {file}");
            return null;
        }

        using var doc = JsonDocument.Parse(File.ReadAllText(file));
        var root = doc.RootElement;
        var map = new ClientMap
        {
            Id = root.S("id"),
            Name = root.S("name"),
            IsSafe = root.S("zoneType") == "SAFE",
            Width = root.I("width"),
            Height = root.I("height"),
            TileSize = root.I("tileSize", 32),
        };

        var rows = new List<string>();
        foreach (var row in root.GetProperty("tiles").EnumerateArray()) rows.Add(row.GetString() ?? "");
        map.Rows = rows.ToArray();

        foreach (var prop in root.GetProperty("legend").EnumerateObject())
        {
            var v = prop.Value;
            map.Legend[prop.Name[0]] = new TileDef(v.S("name"), Color.FromHtml(v.S("color", "#ff00ff")), v.B("solid"));
        }
        foreach (var w in root.GetProperty("warps").EnumerateArray())
        {
            map.Warps.Add(new ClientWarp(w.S("id"), w.D("x"), w.D("y"), w.D("w"), w.D("h"), w.S("targetZone")));
        }
        if (root.TryGetProperty("spawn", out var spawn))
        {
            map.SpawnX = spawn.D("x");
            map.SpawnY = spawn.D("y");
        }
        return map;
    }
}
