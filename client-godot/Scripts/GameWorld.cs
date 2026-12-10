using System.Text.Json;
using Godot;

namespace Tiniri;

/// <summary>Game scene root: routes server messages to the renderer, player and HUD.</summary>
public partial class GameWorld : Node2D
{
    private NetworkClient _net = null!;
    private ZoneRenderer _renderer = null!;
    private PlayerController _player = null!;
    private HudController _hud = null!;
    private Camera2D _camera = null!;
    private ClientMap? _map;
    private string _selfId = "";
    private double _clockOffset = double.NaN;
    private bool _redirecting;

    private const double InterpDelay = 0.1;

    public override void _Ready()
    {
        _net = GetNode<NetworkClient>("/root/NetworkClient");
        _renderer = GetNode<ZoneRenderer>("ZoneRenderer");
        _player = GetNode<PlayerController>("PlayerController");
        _hud = GetNode<HudController>("HudController");
        _camera = _player.GetNode<Camera2D>("Camera2D");

        if (!_net.IsOpen || string.IsNullOrEmpty(Session.Token))
        {
            ReturnToLogin();
            return;
        }

        _player.Setup(_net);
        _player.SkillPressed += _hud.StartCooldown;
        _hud.ChatSubmitted += _net.SendChat;
        _hud.SetSkills(SkillTable.ForMastery(Session.Mastery));

        _net.Message += OnMessage;
        _net.Closed += OnClosed;
        _net.SendJoinZone(Session.Zone);
    }

    public override void _ExitTree()
    {
        if (_net == null) return;
        _net.Message -= OnMessage;
        _net.Closed -= OnClosed;
    }

    public override void _Process(double delta)
    {
        _player.InputBlocked = _hud.ChatFocused;
        if (!double.IsNaN(_clockOffset))
        {
            EntityView.RenderTime = Time.GetTicksMsec() / 1000.0 + _clockOffset - InterpDelay;
        }
    }

    private void OnClosed(string reason)
    {
        GD.Print($"Disconnected: {reason}");
        Session.Token = "";
        ReturnToLogin();
    }

    private void ReturnToLogin()
    {
        if (_redirecting) return;
        _redirecting = true;
        CallDeferred(nameof(DeferredChangeScene));
    }

    private void DeferredChangeScene() => GetTree().ChangeSceneToFile("res://Scenes/Login.tscn");

    private void OnMessage(string type, JsonElement msg)
    {
        switch (type)
        {
            case "ZONE_JOINED": OnZoneJoined(msg); break;
            case "ZONE_SNAPSHOT": OnSnapshot(msg); break;
            case "PROJECTILE_SPAWN":
                _renderer.SpawnProjectile(msg.S("id"), msg.S("skill"),
                    new Vector2((float)msg.D("x"), (float)msg.D("y")),
                    new Vector2((float)msg.D("vx"), (float)msg.D("vy")));
                break;
            case "CAST_SKILL":
                _renderer.SpawnCastFx(msg.S("skill"), new Vector2((float)msg.D("x"), (float)msg.D("y")),
                    new Vector2((float)msg.D("fx"), (float)msg.D("fy")));
                break;
            case "DAMAGE_EVENT": OnDamage(msg); break;
            case "CHANNEL_STATE":
                if (msg.S("entityId") == _selfId) _player.SetChanneling(msg.B("active"));
                break;
            case "CHAT_MSG":
                _hud.AddChat(msg.S("from"), msg.S("text"), msg.S("fromId") == "system");
                break;
            case "ERROR": _hud.Toast(msg.S("message", msg.S("code"))); break;
        }
    }

    private void OnZoneJoined(JsonElement msg)
    {
        string zone = msg.S("zone");
        var map = ClientMap.Load(zone);
        if (map == null)
        {
            _hud.Toast($"Missing map file for {zone}", 6);
            return;
        }

        _map = map;
        _selfId = msg.S("selfId");
        Session.Zone = zone;
        _renderer.SelfId = _selfId;
        _renderer.LoadMap(map);
        _player.EnterZone(map, msg.D("x"), msg.D("y"));
        _hud.SetZone(msg.S("name", map.Name), msg.S("zoneType") == "SAFE");

        _camera.LimitLeft = 0;
        _camera.LimitTop = 0;
        _camera.LimitRight = map.Width * (int)ZoneRenderer.TileSize;
        _camera.LimitBottom = map.Height * (int)ZoneRenderer.TileSize;
        _camera.ResetSmoothing();
    }

    private void OnSnapshot(JsonElement snap)
    {
        if (_map == null || snap.S("zone") != _map.Id) return;

        double offset = snap.D("time") / 1000.0 - Time.GetTicksMsec() / 1000.0;
        _clockOffset = double.IsNaN(_clockOffset) ? offset : Mathf.Lerp(_clockOffset, offset, 0.05);
        if (Mathf.Abs(offset - _clockOffset) > 1.0) _clockOffset = offset;

        var self = _renderer.ApplySnapshot(snap);
        if (self is JsonElement e)
        {
            _player.ApplyServerState(e);
            _hud.SetStats(_player.Hp, _player.MaxHp, _player.Energy, _player.MaxEnergy, _player.Dead);
        }
    }

    private void OnDamage(JsonElement msg)
    {
        bool blocked = msg.B("blocked");
        bool toSelf = msg.S("targetId") == _selfId;
        string text = blocked ? $"Blocked {msg.I("amount")}" : msg.I("amount").ToString();
        var color = toSelf ? new Color("ff5555") : blocked ? new Color("8ecae6") : new Color("ffd166");
        _renderer.SpawnDamageText(new Vector2((float)msg.D("x"), (float)msg.D("y")), text, color);
    }
}
