using System.Collections.Generic;
using System.Text.Json;
using Godot;

namespace Tiniri;

/// <summary>Renders the active zone plus interpolated remote entities, projectiles and combat effects.</summary>
public partial class ZoneRenderer : Node2D
{
    public const float TileSize = 32f;

    private sealed partial class TileLayer : Node2D
    {
        public ClientMap? Map;

        public override void _Draw()
        {
            if (Map == null) return;
            for (int y = 0; y < Map.Height; y++)
            {
                for (int x = 0; x < Map.Width; x++)
                {
                    if (!Map.Legend.TryGetValue(Map.Rows[y][x], out var def)) continue;
                    var rect = new Rect2(x * TileSize, y * TileSize, TileSize, TileSize);
                    // deterministic per-tile shade so large flat areas don't look empty
                    float shade = ((x * 73856093) ^ (y * 19349663)) % 7 / 100f - 0.03f;
                    var c = new Color(Mathf.Clamp(def.Color.R + shade, 0, 1), Mathf.Clamp(def.Color.G + shade, 0, 1),
                        Mathf.Clamp(def.Color.B + shade, 0, 1));
                    DrawRect(rect, c);
                    if (def.Solid)
                    {
                        DrawRect(new Rect2(rect.Position, new Vector2(TileSize, 4)), c.Lightened(0.25f));
                        DrawRect(new Rect2(rect.Position + new Vector2(0, TileSize - 5), new Vector2(TileSize, 5)), c.Darkened(0.35f));
                    }
                    else
                    {
                        DrawRect(rect, c.Darkened(0.12f), false, 1);
                    }
                }
            }
        }
    }

    private readonly TileLayer _tiles = new();
    private readonly Node2D _entityLayer = new();
    private readonly Node2D _fxLayer = new() { ZIndex = 8 };
    private readonly Dictionary<string, EntityView> _entities = new();
    private readonly Dictionary<string, ProjectileView> _projectiles = new();
    private ClientMap? _map;
    private double _time;

    public string SelfId = "";

    public override void _Ready()
    {
        AddChild(_tiles);
        AddChild(_entityLayer);
        AddChild(_fxLayer);
    }

    public void LoadMap(ClientMap map)
    {
        _map = map;
        foreach (var node in _entityLayer.GetChildren()) node.QueueFree();
        foreach (var node in _fxLayer.GetChildren()) node.QueueFree();
        _entities.Clear();
        _projectiles.Clear();
        _tiles.Map = map;
        _tiles.QueueRedraw();
        QueueRedraw();
    }

    public override void _Process(double delta)
    {
        _time += delta;
        if (_map != null) QueueRedraw();
    }

    public override void _Draw()
    {
        if (_map == null) return;
        foreach (var w in _map.Warps)
        {
            var rect = new Rect2((float)w.X * TileSize, (float)w.Y * TileSize, (float)w.W * TileSize, (float)w.H * TileSize);
            float pulse = 0.5f + 0.25f * Mathf.Sin((float)_time * 3f);
            DrawRect(rect, new Color(0.65f, 0.35f, 0.95f, pulse * 0.6f));
            DrawRect(rect, new Color(0.85f, 0.6f, 1f, 0.9f), false, 2);
            var font = ThemeDB.FallbackFont;
            string label = "> " + w.TargetZone.Replace('_', ' ');
            DrawString(font, rect.Position + new Vector2(-40, -6), label, HorizontalAlignment.Center,
                rect.Size.X + 80, 13, Colors.White);
        }
    }

    /// <summary>Applies a snapshot; returns the self entity JSON (if present) for the player controller.</summary>
    public JsonElement? ApplySnapshot(JsonElement snap)
    {
        double time = snap.D("time") / 1000.0;
        JsonElement? self = null;
        var seen = new HashSet<string>();

        if (snap.TryGetProperty("entities", out var ents))
        {
            foreach (var e in ents.EnumerateArray())
            {
                string id = e.S("id");
                if (id == SelfId)
                {
                    self = e;
                    continue;
                }
                seen.Add(id);
                if (!_entities.TryGetValue(id, out var view))
                {
                    view = new EntityView { Id = id, Kind = e.S("kind") };
                    view.Body = BodyColor(e);
                    _entities[id] = view;
                    _entityLayer.AddChild(view);
                }
                view.DisplayName = e.S("name");
                view.Hp = e.I("hp");
                view.MaxHp = e.I("maxHp");
                view.Blocking = e.B("blocking");
                view.Channeling = e.B("channeling");
                view.Dead = e.B("dead");
                view.Push(time, new Vector2((float)e.D("x"), (float)e.D("y")), new Vector2((float)e.D("fx"), (float)e.D("fy")));
            }
        }
        RemoveMissing(_entities, seen);

        var seenProj = new HashSet<string>();
        if (snap.TryGetProperty("projectiles", out var projs))
        {
            foreach (var p in projs.EnumerateArray())
            {
                string id = p.S("id");
                seenProj.Add(id);
                var pos = new Vector2((float)p.D("x"), (float)p.D("y"));
                var vel = new Vector2((float)p.D("vx"), (float)p.D("vy"));
                if (!_projectiles.TryGetValue(id, out var view))
                {
                    view = AddProjectile(id, p.S("skill"), pos, vel);
                }
                view.Sync(pos, vel);
            }
        }
        RemoveMissing(_projectiles, seenProj);
        return self;
    }

    private static void RemoveMissing<T>(Dictionary<string, T> views, HashSet<string> seen) where T : Node
    {
        var gone = new List<string>();
        foreach (var kv in views)
        {
            if (!seen.Contains(kv.Key)) gone.Add(kv.Key);
        }
        foreach (var id in gone)
        {
            views[id].QueueFree();
            views.Remove(id);
        }
    }

    private static Color BodyColor(JsonElement e)
    {
        if (e.S("kind") == "PLAYER") return new Color("d9a441");
        return e.S("type") switch
        {
            "SAND_WRAITH" => new Color("9b6bd1"),
            "DUNE_SCORPION" => new Color("c0502e"),
            "SANDSTONE_GOLEM" => new Color("7d7468"),
            _ => new Color("b03030"),
        };
    }

    public static Color SkillColor(string skill) => skill switch
    {
        _ when skill.StartsWith("SAND") || skill.StartsWith("DUST") => new Color("e6c27a"),
        _ when skill.StartsWith("EMBER") || skill.StartsWith("FLARE") => new Color("ff7a2e"),
        _ when skill.StartsWith("STONE") || skill == "QUAKE" => new Color("a8a39a"),
        _ when skill.StartsWith("WIND") || skill == "GALE" || skill.StartsWith("ZEPHYR") => new Color("8ee8e0"),
        _ => Colors.White,
    };

    private ProjectileView AddProjectile(string id, string skill, Vector2 pos, Vector2 vel)
    {
        var view = new ProjectileView { TilePos = pos, Velocity = vel, Tint = SkillColor(skill), Position = pos * TileSize };
        _projectiles[id] = view;
        _fxLayer.AddChild(view);
        return view;
    }

    public void SpawnProjectile(string id, string skill, Vector2 pos, Vector2 vel)
    {
        if (!_projectiles.ContainsKey(id)) AddProjectile(id, skill, pos, vel);
    }

    public void SpawnCastFx(string skill, Vector2 tilePos, Vector2 facing)
    {
        SkillFx.Shape? shape = skill == "MELEE" ? SkillFx.Shape.Slash
            : SkillTable.IsNova(skill) ? SkillFx.Shape.Ring
            : SkillTable.IsDash(skill) ? SkillFx.Shape.Trail
            : null;
        if (shape == null) return;
        var color = skill == "MELEE" ? new Color("fff2cc") : SkillColor(skill);
        _fxLayer.AddChild(new SkillFx
        {
            Kind = shape.Value,
            Position = tilePos * TileSize,
            Direction = facing.LengthSquared() > 0.001f ? facing.Normalized() : Vector2.Right,
            RadiusPx = 3 * TileSize,
            Tint = color,
        });
    }

    public void SpawnDamageText(Vector2 tilePos, string text, Color color)
    {
        var label = new Label
        {
            Text = text,
            Position = tilePos * TileSize + new Vector2(-20, -40),
            Modulate = color,
            ZIndex = 20,
        };
        label.AddThemeFontSizeOverride("font_size", 16);
        label.AddThemeColorOverride("font_outline_color", Colors.Black);
        label.AddThemeConstantOverride("outline_size", 4);
        _fxLayer.AddChild(label);
        var tween = label.CreateTween();
        tween.SetParallel(true);
        tween.TweenProperty(label, "position:y", label.Position.Y - 28, 0.8);
        tween.TweenProperty(label, "modulate:a", 0.0, 0.8);
        tween.Chain().TweenCallback(Callable.From(label.QueueFree));
    }
}
