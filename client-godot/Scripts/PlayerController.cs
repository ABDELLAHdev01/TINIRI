using System;
using System.Text.Json;
using Godot;

namespace Tiniri;

/// <summary>Local player: input, client-side prediction with server reconciliation, and drawing.</summary>
public partial class PlayerController : Node2D
{
    private const float Speed = 4.6f;
    private const float BlockFactor = 0.4f;
    private const float Radius = 0.35f;
    private const double HeartbeatInterval = 0.1;

    public event Action<int>? SkillPressed;

    public bool InputBlocked;
    public string DisplayName = "";
    public int Hp = 100, MaxHp = 100;
    public double Energy = 100, MaxEnergy = 100;
    public bool Dead;

    private NetworkClient? _net;
    private ClientMap? _map;
    private Vector2 _pos;
    private Vector2 _facing = Vector2.Right;
    private Vector2 _lastSent = new(float.NaN, 0);
    private double _sinceSend;
    private long _seq;
    private bool _blockHeld;
    private bool _blocking;
    private bool _channeling;

    public Vector2 TilePos => _pos;

    public void Setup(NetworkClient net) => _net = net;

    public void EnterZone(ClientMap map, double x, double y)
    {
        _map = map;
        _pos = new Vector2((float)x, (float)y);
        Position = _pos * ZoneRenderer.TileSize;
        _lastSent = new Vector2(float.NaN, 0);
        _blockHeld = false;
        _blocking = false;
        _channeling = false;
        ResetCamera();
    }

    public void SetChanneling(bool active) => _channeling = active;

    private void ResetCamera()
    {
        if (GetNodeOrNull<Camera2D>("Camera2D") is { } cam) cam.ResetSmoothing();
    }

    /// <summary>Authoritative state for this player (from a snapshot).</summary>
    public void ApplyServerState(JsonElement e)
    {
        Hp = e.I("hp");
        MaxHp = e.I("maxHp", 100);
        Energy = e.D("energy");
        MaxEnergy = e.D("maxEnergy", 100);
        DisplayName = e.S("name");
        Dead = e.B("dead");
        _blocking = e.B("blocking");
        _channeling = e.B("channeling");

        var server = new Vector2((float)e.D("x"), (float)e.D("y"));
        var error = server - _pos;
        float dist = error.Length();
        bool moving = _lastSent.LengthSquared() > 0.0001f;

        if (dist > 3f || Dead)
        {
            _pos = server;
        }
        else if (moving ? dist > 1.5f : dist > 0.05f)
        {
            _pos += error * 0.25f;
        }
    }

    public override void _UnhandledKeyInput(InputEvent @event)
    {
        if (@event is not InputEventKey key || _net == null || InputBlocked) return;

        if (key.Keycode == Key.Shift)
        {
            if (key.Pressed != _blockHeld && !key.IsEcho())
            {
                _blockHeld = key.Pressed;
                _net.SendCast("BLOCK", _blockHeld, _facing.X, _facing.Y);
            }
            return;
        }

        if (!key.Pressed || key.IsEcho() || Dead) return;

        switch (key.Keycode)
        {
            case Key.Space:
                _net.SendCast("MELEE", true, _facing.X, _facing.Y);
                GetViewport().SetInputAsHandled();
                break;
            case Key.C:
                _net.SendCast("CHANNEL", !_channeling, _facing.X, _facing.Y);
                break;
            case Key.Key1:
            case Key.Key2:
            case Key.Key3:
                int idx = (int)key.Keycode - (int)Key.Key1;
                _net.SendCast($"SKILL_{idx + 1}", true, _facing.X, _facing.Y);
                SkillPressed?.Invoke(idx);
                break;
        }
    }

    public override void _Process(double delta)
    {
        if (_net == null || _map == null) return;

        Vector2 dir = Vector2.Zero;
        if (!InputBlocked && !Dead)
        {
            if (Input.IsKeyPressed(Key.A) || Input.IsKeyPressed(Key.Left)) dir.X -= 1;
            if (Input.IsKeyPressed(Key.D) || Input.IsKeyPressed(Key.Right)) dir.X += 1;
            if (Input.IsKeyPressed(Key.W) || Input.IsKeyPressed(Key.Up)) dir.Y -= 1;
            if (Input.IsKeyPressed(Key.S) || Input.IsKeyPressed(Key.Down)) dir.Y += 1;
        }

        // Send on change and as a ~10 Hz heartbeat (the server zeroes stale input).
        _sinceSend += delta;
        bool changed = float.IsNaN(_lastSent.X) || dir != _lastSent;
        if (changed || (dir != Vector2.Zero && _sinceSend >= HeartbeatInterval))
        {
            _net.SendMove(++_seq, dir.X, dir.Y);
            _lastSent = dir;
            _sinceSend = 0;
        }

        if (dir != Vector2.Zero)
        {
            dir = dir.Normalized();
            _facing = dir;
            if (!_channeling) Predict(dir, (float)delta);
        }

        Position = _pos * ZoneRenderer.TileSize;
        QueueRedraw();
    }

    private void Predict(Vector2 dir, float delta)
    {
        float speed = Speed * (_blocking || _blockHeld ? BlockFactor : 1f);
        var step = dir * speed * delta;
        // axis-separated so the player slides along walls, matching the server
        var next = new Vector2(_pos.X + step.X, _pos.Y);
        if (!_map!.Collides(next.X, next.Y, Radius)) _pos = next;
        next = new Vector2(_pos.X, _pos.Y + step.Y);
        if (!_map.Collides(next.X, next.Y, Radius)) _pos = next;
    }

    public override void _Draw()
    {
        EntityArt.DrawBody(this, new Color("3fb8af"), DisplayName, Hp, MaxHp, _facing,
            _blocking || _blockHeld, _channeling, Dead, MaxEnergy > 0 ? Energy / MaxEnergy : 0);
    }
}
