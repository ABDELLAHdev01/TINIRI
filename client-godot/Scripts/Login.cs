using System;
using System.Collections.Generic;
using System.Text.Json;
using System.Threading.Tasks;
using Godot;

namespace Tiniri;

/// <summary>Register / log in, create or pick a character, then connect to the game server.</summary>
public partial class Login : Control
{
    private static readonly string[] Factions = { "MARRAKECH", "FEZ", "SIJILMASSA", "TANGIER" };
    private static readonly string[] Masteries = { "SAND", "EMBER", "ATLAS_STONE", "WIND" };

    private NetworkClient _net = null!;
    private LineEdit _host = null!, _user = null!, _pass = null!, _charName = null!;
    private OptionButton _faction = null!, _mastery = null!;
    private ItemList _characters = null!;
    private Label _status = null!;
    private Button _register = null!, _login = null!, _create = null!, _play = null!;
    private Control _authBox = null!, _charBox = null!;
    private List<CharacterDto> _list = new();
    private bool _busy;
    private bool _awaitingAuth;

    public override void _Ready()
    {
        _net = GetNode<NetworkClient>("/root/NetworkClient");
        _net.Opened += OnSocketOpened;
        _net.Closed += OnSocketClosed;
        _net.Message += OnMessage;
        BuildUi();
    }

    public override void _ExitTree()
    {
        _net.Opened -= OnSocketOpened;
        _net.Closed -= OnSocketClosed;
        _net.Message -= OnMessage;
    }

    private void BuildUi()
    {
        var bg = new ColorRect { Color = new Color("1b1220") };
        bg.SetAnchorsPreset(LayoutPreset.FullRect);
        AddChild(bg);

        var center = new CenterContainer();
        center.SetAnchorsPreset(LayoutPreset.FullRect);
        AddChild(center);

        var panel = new PanelContainer { CustomMinimumSize = new Vector2(460, 0) };
        center.AddChild(panel);
        var margin = new MarginContainer();
        foreach (var side in new[] { "left", "right", "top", "bottom" }) margin.AddThemeConstantOverride("margin_" + side, 20);
        panel.AddChild(margin);
        var root = new VBoxContainer();
        root.AddThemeConstantOverride("separation", 10);
        margin.AddChild(root);

        var title = new Label { Text = "TINIRI", HorizontalAlignment = HorizontalAlignment.Center };
        title.AddThemeFontSizeOverride("font_size", 40);
        title.AddThemeColorOverride("font_color", new Color("e0b341"));
        root.AddChild(title);
        root.AddChild(new Label { Text = "Sands of the Amazigh - dark fantasy MMORPG", HorizontalAlignment = HorizontalAlignment.Center });

        _host = AddField(root, "Server", Session.Host);

        _authBox = new VBoxContainer();
        root.AddChild(_authBox);
        _user = AddField((VBoxContainer)_authBox, "Username", "");
        _pass = AddField((VBoxContainer)_authBox, "Password", "", secret: true);
        _pass.TextSubmitted += text => _ = AuthenticateAsync(register: false);
        var buttons = new HBoxContainer();
        buttons.AddThemeConstantOverride("separation", 10);
        _login = new Button { Text = "Log in", SizeFlagsHorizontal = SizeFlags.ExpandFill };
        _register = new Button { Text = "Register", SizeFlagsHorizontal = SizeFlags.ExpandFill };
        _login.Pressed += () => _ = AuthenticateAsync(register: false);
        _register.Pressed += () => _ = AuthenticateAsync(register: true);
        buttons.AddChild(_login);
        buttons.AddChild(_register);
        _authBox.AddChild(buttons);

        _charBox = new VBoxContainer { Visible = false };
        root.AddChild(_charBox);
        var charVBox = (VBoxContainer)_charBox;
        charVBox.AddChild(new Label { Text = "Your characters" });
        _characters = new ItemList { CustomMinimumSize = new Vector2(0, 90) };
        _characters.ItemActivated += index => _ = PlayAsync();
        charVBox.AddChild(_characters);
        _play = new Button { Text = "Play selected character" };
        _play.Pressed += () => _ = PlayAsync();
        charVBox.AddChild(_play);

        charVBox.AddChild(new HSeparator());
        charVBox.AddChild(new Label { Text = "Create a new character" });
        _charName = AddField(charVBox, "Name", "");
        _faction = AddOption(charVBox, "City-state", Factions);
        _mastery = AddOption(charVBox, "Starter mastery", Masteries);
        _create = new Button { Text = "Create character" };
        _create.Pressed += () => _ = CreateCharacterAsync();
        charVBox.AddChild(_create);

        _status = new Label { AutowrapMode = TextServer.AutowrapMode.WordSmart, CustomMinimumSize = new Vector2(0, 40) };
        root.AddChild(_status);
        SetStatus("Log in or register to begin.");
    }

    private static LineEdit AddField(VBoxContainer parent, string label, string value, bool secret = false)
    {
        var row = new HBoxContainer();
        row.AddChild(new Label { Text = label, CustomMinimumSize = new Vector2(120, 0) });
        var edit = new LineEdit { Text = value, Secret = secret, SizeFlagsHorizontal = SizeFlags.ExpandFill };
        row.AddChild(edit);
        parent.AddChild(row);
        return edit;
    }

    private static OptionButton AddOption(VBoxContainer parent, string label, string[] items)
    {
        var row = new HBoxContainer();
        row.AddChild(new Label { Text = label, CustomMinimumSize = new Vector2(120, 0) });
        var option = new OptionButton { SizeFlagsHorizontal = SizeFlags.ExpandFill };
        foreach (var item in items) option.AddItem(item);
        row.AddChild(option);
        parent.AddChild(row);
        return option;
    }

    private void SetStatus(string text, bool error = false)
    {
        _status.Text = text;
        _status.AddThemeColorOverride("font_color", error ? new Color("ff6b5e") : new Color("cfd8dc"));
    }

    private void SetBusy(bool busy)
    {
        _busy = busy;
        foreach (var b in new[] { _login, _register, _create, _play }) b.Disabled = busy;
    }

    private async Task AuthenticateAsync(bool register)
    {
        if (_busy) return;
        Session.Host = _host.Text.Trim();
        SetBusy(true);
        SetStatus(register ? "Registering..." : "Logging in...");
        try
        {
            var result = register
                ? await ApiClient.RegisterAsync(_user.Text.Trim(), _pass.Text)
                : await ApiClient.LoginAsync(_user.Text.Trim(), _pass.Text);
            Session.Token = result.Token;
            Session.Username = result.Username;
            _authBox.Visible = false;
            _charBox.Visible = true;
            await RefreshCharactersAsync();
            SetStatus($"Welcome, {result.Username}.");
        }
        catch (ApiException e)
        {
            SetStatus(e.Message, error: true);
        }
        finally
        {
            SetBusy(false);
        }
    }

    private async Task RefreshCharactersAsync()
    {
        _list = await ApiClient.ListCharactersAsync();
        _characters.Clear();
        foreach (var c in _list)
        {
            _characters.AddItem($"{c.Name}  -  {c.FactionName}  -  {c.Mastery}  (Lv {c.Level})");
        }
        if (_list.Count > 0) _characters.Select(0);
    }

    private async Task CreateCharacterAsync()
    {
        if (_busy) return;
        SetBusy(true);
        try
        {
            await ApiClient.CreateCharacterAsync(_charName.Text.Trim(),
                Factions[_faction.Selected], Masteries[_mastery.Selected]);
            await RefreshCharactersAsync();
            _charName.Text = "";
            SetStatus("Character created.");
        }
        catch (ApiException e)
        {
            SetStatus(e.Message, error: true);
        }
        finally
        {
            SetBusy(false);
        }
    }

    private Task PlayAsync()
    {
        var selected = _characters.GetSelectedItems();
        if (_busy || selected.Length == 0)
        {
            if (selected.Length == 0) SetStatus("Pick or create a character first.", error: true);
            return Task.CompletedTask;
        }

        var c = _list[selected[0]];
        Session.CharacterId = c.Id;
        Session.CharacterName = c.Name;
        Session.Faction = c.Faction;
        Session.Mastery = c.Mastery;
        Session.Zone = c.ZoneId;
        Session.SkillIds = c.Skills;

        SetBusy(true);
        SetStatus($"Connecting to {Session.WsUrl} ...");
        _awaitingAuth = true;
        var err = _net.Connect(Session.WsUrl);
        if (err != Error.Ok)
        {
            _awaitingAuth = false;
            SetBusy(false);
            SetStatus($"Cannot open connection ({err}).", error: true);
        }
        return Task.CompletedTask;
    }

    private void OnSocketOpened()
    {
        if (_awaitingAuth) _net.SendAuth();
    }

    private void OnSocketClosed(string reason)
    {
        if (!_awaitingAuth) return;
        _awaitingAuth = false;
        SetBusy(false);
        SetStatus(reason, error: true);
    }

    private void OnMessage(string type, JsonElement msg)
    {
        if (!_awaitingAuth) return;
        switch (type)
        {
            case "AUTH_OK":
                _awaitingAuth = false;
                Session.Zone = msg.S("zone", Session.Zone);
                GetTree().ChangeSceneToFile("res://Scenes/GameWorld.tscn");
                break;
            case "ERROR":
                _awaitingAuth = false;
                SetBusy(false);
                SetStatus(msg.S("message", "Server error"), error: true);
                _net.Disconnect();
                break;
        }
    }
}
