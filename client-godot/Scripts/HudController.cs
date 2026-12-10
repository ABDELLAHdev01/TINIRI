using System;
using System.Collections.Generic;
using Godot;

namespace Tiniri;

/// <summary>Zone banner, HP/energy bars, skill bar, chat and overlays. Built in code.</summary>
public partial class HudController : CanvasLayer
{
    public event Action<string>? ChatSubmitted;

    private PanelContainer _banner = null!;
    private Label _bannerText = null!;
    private ProgressBar _hp = null!, _energy = null!;
    private Label _hpText = null!, _energyText = null!;
    private RichTextLabel _chatLog = null!;
    private LineEdit _chatInput = null!;
    private Label _status = null!;
    private ColorRect _deathOverlay = null!;
    private readonly List<(ColorRect Cover, Label Key, Label Name, double Cooldown, double Left)> _slots = new();
    private HBoxContainer _skillBar = null!;
    private double _statusTimer;

    public bool ChatFocused => _chatInput.HasFocus();

    public override void _Ready()
    {
        var root = new Control();
        root.SetAnchorsPreset(Control.LayoutPreset.FullRect);
        root.MouseFilter = Control.MouseFilterEnum.Ignore;
        AddChild(root);

        BuildBanner(root);
        BuildBars(root);
        BuildSkillBar(root);
        BuildChat(root);

        _status = new Label { HorizontalAlignment = HorizontalAlignment.Center };
        _status.SetAnchorsPreset(Control.LayoutPreset.CenterTop);
        _status.Position = new Vector2(-200, 70);
        _status.Size = new Vector2(400, 24);
        _status.AddThemeColorOverride("font_outline_color", Colors.Black);
        _status.AddThemeConstantOverride("outline_size", 4);
        root.AddChild(_status);

        _deathOverlay = new ColorRect { Color = new Color(0.4f, 0, 0, 0.45f), Visible = false, MouseFilter = Control.MouseFilterEnum.Ignore };
        _deathOverlay.SetAnchorsPreset(Control.LayoutPreset.FullRect);
        var dead = new Label { Text = "YOU HAVE FALLEN\nReturning to the Medina...", HorizontalAlignment = HorizontalAlignment.Center };
        dead.SetAnchorsPreset(Control.LayoutPreset.Center);
        dead.Position = new Vector2(-150, -20);
        dead.Size = new Vector2(300, 60);
        dead.AddThemeFontSizeOverride("font_size", 24);
        _deathOverlay.AddChild(dead);
        root.AddChild(_deathOverlay);
    }

    private void BuildBanner(Control root)
    {
        _banner = new PanelContainer();
        _banner.SetAnchorsPreset(Control.LayoutPreset.CenterTop);
        _banner.Position = new Vector2(-150, 12);
        _banner.CustomMinimumSize = new Vector2(300, 40);
        _bannerText = new Label { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        _bannerText.AddThemeFontSizeOverride("font_size", 18);
        _banner.AddChild(_bannerText);
        root.AddChild(_banner);
    }

    private void BuildBars(Control root)
    {
        var box = new VBoxContainer { Position = new Vector2(16, 16), CustomMinimumSize = new Vector2(240, 0) };
        (_hp, _hpText) = MakeBar(box, new Color("c0392b"));
        (_energy, _energyText) = MakeBar(box, new Color("2e86de"));
        root.AddChild(box);
    }

    private static (ProgressBar, Label) MakeBar(Control parent, Color fill)
    {
        var bar = new ProgressBar { CustomMinimumSize = new Vector2(240, 22), ShowPercentage = false, MaxValue = 100, Value = 100 };
        bar.AddThemeStyleboxOverride("fill", new StyleBoxFlat { BgColor = fill });
        bar.AddThemeStyleboxOverride("background", new StyleBoxFlat { BgColor = new Color(0, 0, 0, 0.6f) });
        var label = new Label { HorizontalAlignment = HorizontalAlignment.Center };
        label.SetAnchorsPreset(Control.LayoutPreset.FullRect);
        label.AddThemeFontSizeOverride("font_size", 13);
        bar.AddChild(label);
        parent.AddChild(bar);
        return (bar, label);
    }

    private void BuildSkillBar(Control root)
    {
        _skillBar = new HBoxContainer();
        _skillBar.AddThemeConstantOverride("separation", 8);
        _skillBar.SetAnchorsPreset(Control.LayoutPreset.CenterBottom);
        _skillBar.Position = new Vector2(-170, -84);
        root.AddChild(_skillBar);
    }

    private void BuildChat(Control root)
    {
        var box = new VBoxContainer();
        box.SetAnchorsPreset(Control.LayoutPreset.BottomLeft);
        box.Position = new Vector2(16, -190);
        box.CustomMinimumSize = new Vector2(380, 174);

        _chatLog = new RichTextLabel
        {
            BbcodeEnabled = true,
            ScrollFollowing = true,
            CustomMinimumSize = new Vector2(380, 140),
            MouseFilter = Control.MouseFilterEnum.Ignore,
        };
        _chatLog.AddThemeColorOverride("default_color", Colors.White);
        _chatLog.AddThemeColorOverride("font_outline_color", Colors.Black);
        _chatLog.AddThemeConstantOverride("outline_size", 3);
        box.AddChild(_chatLog);

        _chatInput = new LineEdit { PlaceholderText = "Press Enter to chat...", MaxLength = 200 };
        _chatInput.TextSubmitted += OnChatSubmitted;
        _chatInput.FocusExited += () => _chatInput.Text = "";
        box.AddChild(_chatInput);
        root.AddChild(box);
    }

    public override void _UnhandledKeyInput(InputEvent @event)
    {
        if (@event is InputEventKey { Pressed: true, Echo: false } key
            && (key.Keycode == Key.Enter || key.Keycode == Key.KpEnter)
            && !_chatInput.HasFocus())
        {
            _chatInput.GrabFocus();
            GetViewport().SetInputAsHandled();
        }
        else if (@event is InputEventKey { Pressed: true, Keycode: Key.Escape } && _chatInput.HasFocus())
        {
            _chatInput.ReleaseFocus();
        }
    }

    private void OnChatSubmitted(string text)
    {
        text = text.Trim();
        _chatInput.Text = "";
        _chatInput.ReleaseFocus();
        if (text.Length > 0) ChatSubmitted?.Invoke(text);
    }

    public void SetZone(string name, bool safe)
    {
        _bannerText.Text = $"{name}  -  {(safe ? "SAFE ZONE" : "DANGER: PvP")}";
        var color = safe ? new Color("1e7a3c") : new Color("9c1c1c");
        _banner.AddThemeStyleboxOverride("panel", new StyleBoxFlat
        {
            BgColor = new Color(color, 0.85f),
            BorderColor = safe ? new Color("6be38a") : new Color("ff6b6b"),
            BorderWidthBottom = 2, BorderWidthTop = 2, BorderWidthLeft = 2, BorderWidthRight = 2,
            CornerRadiusBottomLeft = 6, CornerRadiusBottomRight = 6, CornerRadiusTopLeft = 6, CornerRadiusTopRight = 6,
        });
    }

    public void SetStats(int hp, int maxHp, double energy, double maxEnergy, bool dead)
    {
        _hp.MaxValue = Math.Max(maxHp, 1);
        _hp.Value = hp;
        _hpText.Text = $"HP {hp}/{maxHp}";
        _energy.MaxValue = Math.Max(maxEnergy, 1);
        _energy.Value = energy;
        _energyText.Text = $"Energy {(int)energy}/{(int)maxEnergy}";
        _deathOverlay.Visible = dead;
    }

    public void SetSkills(IReadOnlyList<SkillInfo> skills)
    {
        foreach (var child in _skillBar.GetChildren()) child.QueueFree();
        _slots.Clear();
        for (int i = 0; i < skills.Count; i++)
        {
            var panel = new PanelContainer { CustomMinimumSize = new Vector2(100, 64) };
            var col = new VBoxContainer();
            var key = new Label { Text = $"[{i + 1}]", HorizontalAlignment = HorizontalAlignment.Center };
            var name = new Label { Text = $"{skills[i].Name}\n{skills[i].Cost} EN", HorizontalAlignment = HorizontalAlignment.Center };
            name.AddThemeFontSizeOverride("font_size", 12);
            col.AddChild(key);
            col.AddChild(name);
            panel.AddChild(col);
            var cover = new ColorRect { Color = new Color(0, 0, 0, 0.65f), Visible = false, MouseFilter = Control.MouseFilterEnum.Ignore };
            cover.SetAnchorsPreset(Control.LayoutPreset.FullRect);
            panel.AddChild(cover);
            _skillBar.AddChild(panel);
            _slots.Add((cover, key, name, skills[i].Cooldown, 0));
        }
    }

    public void StartCooldown(int index)
    {
        if (index < 0 || index >= _slots.Count) return;
        var slot = _slots[index];
        if (slot.Left > 0) return;
        _slots[index] = slot with { Left = slot.Cooldown };
        slot.Cover.Visible = true;
    }

    public override void _Process(double delta)
    {
        for (int i = 0; i < _slots.Count; i++)
        {
            var s = _slots[i];
            if (s.Left <= 0) continue;
            s.Left = Math.Max(0, s.Left - delta);
            _slots[i] = s;
            if (s.Left <= 0) s.Cover.Visible = false;
        }
        if (_statusTimer > 0)
        {
            _statusTimer -= delta;
            if (_statusTimer <= 0) _status.Text = "";
        }
    }

    public void Toast(string text, double seconds = 2.5)
    {
        _status.Text = text;
        _statusTimer = seconds;
    }

    public void AddChat(string from, string text, bool system)
    {
        string safeText = text.Replace("[", "[lb]");
        string safeFrom = from.Replace("[", "[lb]");
        _chatLog.AppendText(system
            ? $"[color=#f1c40f]* {safeText}[/color]\n"
            : $"[color=#8ecae6]{safeFrom}[/color]: {safeText}\n");
    }
}
