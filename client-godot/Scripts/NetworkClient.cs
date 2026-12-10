using System;
using System.Text;
using System.Text.Json;
using Godot;

namespace Tiniri;

/// <summary>Autoload singleton owning the WebSocket connection; survives scene changes.</summary>
public partial class NetworkClient : Node
{
    public event Action? Opened;
    public event Action<string>? Closed;
    public event Action<string, JsonElement>? Message;

    private WebSocketPeer? _socket;
    private bool _wasOpen;
    private bool _closedRaised = true;
    private double _pingTimer;

    public bool IsOpen => _socket?.GetReadyState() == WebSocketPeer.State.Open;

    public Error Connect(string url)
    {
        Disconnect();
        _socket = new WebSocketPeer();
        _wasOpen = false;
        _closedRaised = false;
        var err = _socket.ConnectToUrl(url);
        if (err != Error.Ok)
        {
            _socket = null;
            _closedRaised = true;
        }
        return err;
    }

    public void Disconnect()
    {
        if (_socket != null && _socket.GetReadyState() != WebSocketPeer.State.Closed)
        {
            _socket.Close(1000, "client closing");
        }
        _socket = null;
        _closedRaised = true;
        _wasOpen = false;
    }

    public override void _Process(double delta)
    {
        if (_socket == null) return;

        _socket.Poll();
        var state = _socket.GetReadyState();

        if (state == WebSocketPeer.State.Open)
        {
            if (!_wasOpen)
            {
                _wasOpen = true;
                Opened?.Invoke();
            }
            while (_socket != null && _socket.GetAvailablePacketCount() > 0)
            {
                Dispatch(Encoding.UTF8.GetString(_socket.GetPacket()));
            }

            _pingTimer += delta;
            if (_pingTimer >= 5)
            {
                _pingTimer = 0;
                Send(new { t = "PING", ts = (long)Time.GetTicksMsec() });
            }
        }
        else if (state == WebSocketPeer.State.Closed && !_closedRaised)
        {
            _closedRaised = true;
            string reason = _socket.GetCloseReason();
            _socket = null;
            Closed?.Invoke(_wasOpen ? (string.IsNullOrEmpty(reason) ? "Connection closed" : reason)
                                    : "Could not connect to server");
            _wasOpen = false;
        }
    }

    private void Dispatch(string text)
    {
        try
        {
            using var doc = JsonDocument.Parse(text);
            var root = doc.RootElement.Clone();
            Message?.Invoke(root.S("t"), root);
        }
        catch (JsonException e)
        {
            GD.PushWarning($"Bad server message: {e.Message}");
        }
    }

    public void Send(object message)
    {
        if (IsOpen) _socket!.SendText(JsonSerializer.Serialize(message));
    }

    public void SendAuth() => Send(new { t = "AUTH", token = Session.Token, characterId = Session.CharacterId });

    public void SendJoinZone(string zone) => Send(new { t = "JOIN_ZONE", zone });

    public void SendMove(long seq, double dx, double dy) => Send(new { t = "MOVE_INPUT", seq, dx, dy });

    public void SendCast(string skill, bool active = true, double dx = 0, double dy = 0) =>
        Send(new { t = "CAST_SKILL", skill, active, dx, dy });

    public void SendChat(string text) => Send(new { t = "CHAT_MSG", text });

    public override void _ExitTree() => Disconnect();
}
