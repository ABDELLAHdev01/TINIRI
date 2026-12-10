using System;
using System.Collections.Generic;
using Godot;

namespace Tiniri;

public static class EntityArt
{
    public static void DrawBody(CanvasItem c, Color body, string name, int hp, int maxHp, Vector2 facing,
        bool blocking, bool channeling, bool dead, double? energyFraction = null)
    {
        var font = ThemeDB.FallbackFont;
        if (dead)
        {
            c.DrawCircle(Vector2.Zero, 11, new Color(0.25f, 0.25f, 0.25f, 0.55f));
            c.DrawString(font, new Vector2(-40, 4), "X", HorizontalAlignment.Center, 80, 16, new Color(1, 1, 1, 0.6f));
            return;
        }

        c.DrawCircle(new Vector2(0, 9), 9, new Color(0, 0, 0, 0.3f));
        c.DrawCircle(Vector2.Zero, 11, body);
        c.DrawArc(Vector2.Zero, 11, 0, Mathf.Tau, 24, Colors.Black, 2);
        if (facing.LengthSquared() > 0.0001f)
        {
            var dir = facing.Normalized();
            c.DrawLine(dir * 4, dir * 17, Colors.White, 3);
            if (blocking)
            {
                float angle = dir.Angle();
                c.DrawArc(Vector2.Zero, 19, angle - 1.0f, angle + 1.0f, 14, new Color("4fc3f7"), 5);
            }
        }
        if (channeling)
        {
            c.DrawArc(Vector2.Zero, 20, 0, Mathf.Tau, 32, new Color(0.45f, 0.75f, 1f, 0.9f), 2);
            c.DrawArc(Vector2.Zero, 25, 0, Mathf.Tau, 32, new Color(0.45f, 0.75f, 1f, 0.45f), 2);
        }

        float frac = maxHp > 0 ? Mathf.Clamp(hp / (float)maxHp, 0, 1) : 0;
        c.DrawRect(new Rect2(-15, -28, 30, 5), new Color(0, 0, 0, 0.7f));
        c.DrawRect(new Rect2(-14, -27, 28 * frac, 3), frac > 0.35f ? new Color("57d163") : new Color("e5533d"));
        if (energyFraction is double e)
        {
            c.DrawRect(new Rect2(-14, -23, 28 * (float)Math.Clamp(e, 0, 1), 2), new Color("4aa3ff"));
        }
        c.DrawString(font, new Vector2(-50, -33), name, HorizontalAlignment.Center, 100, 12, Colors.White);
    }
}

/// <summary>A remote player or enemy, rendered ~100 ms in the past by interpolating server snapshots.</summary>
public partial class EntityView : Node2D
{
    public static double RenderTime;

    private record struct Sample(double T, Vector2 Pos, Vector2 Facing);

    private readonly List<Sample> _buffer = new();

    public string Id = "";
    public string Kind = "";
    public string DisplayName = "";
    public int Hp, MaxHp;
    public bool Blocking, Channeling, Dead;
    public Color Body = Colors.White;
    public Vector2 Facing = Vector2.Right;
    public Vector2 TilePos => _buffer.Count > 0 ? _buffer[^1].Pos : Vector2.Zero;

    public void Push(double serverTime, Vector2 tilePos, Vector2 facing)
    {
        if (_buffer.Count > 0 && Dead && tilePos.DistanceTo(_buffer[^1].Pos) > 3f)
        {
            _buffer.Clear(); // respawned elsewhere: don't slide across the map
        }
        _buffer.Add(new Sample(serverTime, tilePos, facing));
        if (_buffer.Count > 30) _buffer.RemoveAt(0);
        if (_buffer.Count == 1) Apply(_buffer[0].Pos, _buffer[0].Facing);
    }

    public override void _Process(double delta)
    {
        while (_buffer.Count > 2 && _buffer[1].T <= RenderTime) _buffer.RemoveAt(0);
        if (_buffer.Count == 0) return;

        var a = _buffer[0];
        if (_buffer.Count == 1 || RenderTime <= a.T)
        {
            Apply(a.Pos, a.Facing);
        }
        else
        {
            var b = _buffer[1];
            float t = (float)Mathf.Clamp((RenderTime - a.T) / Math.Max(b.T - a.T, 1e-6), 0, 1);
            Apply(a.Pos.Lerp(b.Pos, t), b.Facing);
        }
        QueueRedraw();
    }

    private void Apply(Vector2 tilePos, Vector2 facing)
    {
        Position = tilePos * ZoneRenderer.TileSize;
        Facing = facing;
    }

    public override void _Draw() =>
        EntityArt.DrawBody(this, Body, DisplayName, Hp, MaxHp, Facing, Blocking, Channeling, Dead);
}

/// <summary>Dead-reckons along its velocity and eases toward the authoritative position.</summary>
public partial class ProjectileView : Node2D
{
    public Vector2 TilePos;
    public Vector2 Velocity;
    public Color Tint = Colors.White;

    public void Sync(Vector2 serverPos, Vector2 velocity)
    {
        Velocity = velocity;
        TilePos = TilePos.Lerp(serverPos, 0.5f);
    }

    public override void _Process(double delta)
    {
        TilePos += Velocity * (float)delta;
        Position = TilePos * ZoneRenderer.TileSize;
        QueueRedraw();
    }

    public override void _Draw()
    {
        var dir = Velocity.LengthSquared() > 0.001f ? Velocity.Normalized() : Vector2.Right;
        DrawLine(-dir * 14, Vector2.Zero, new Color(Tint, 0.35f), 6);
        DrawCircle(Vector2.Zero, 6, Tint);
        DrawCircle(Vector2.Zero, 3, Colors.White);
    }
}

/// <summary>Short-lived attack visual (melee slash, nova ring, dash trail).</summary>
public partial class SkillFx : Node2D
{
    public enum Shape { Slash, Ring, Trail }

    public Shape Kind;
    public Vector2 Direction = Vector2.Right;
    public float RadiusPx = 40;
    public Color Tint = Colors.White;
    private double _age;
    private const double Life = 0.28;

    public override void _Process(double delta)
    {
        _age += delta;
        if (_age >= Life)
        {
            QueueFree();
            return;
        }
        QueueRedraw();
    }

    public override void _Draw()
    {
        float t = (float)(_age / Life);
        var color = new Color(Tint, 1f - t);
        switch (Kind)
        {
            case Shape.Slash:
            {
                float angle = Direction.Angle();
                var center = Direction * 28;
                DrawArc(center, 26, angle - 1.0f, angle + 1.0f, 16, color, 6);
                break;
            }
            case Shape.Ring:
                DrawArc(Vector2.Zero, RadiusPx * (0.3f + 0.7f * t), 0, Mathf.Tau, 40, color, 5);
                break;
            default:
                DrawLine(Vector2.Zero, -Direction * 54 * (1 - t), color, 8);
                break;
        }
    }
}
