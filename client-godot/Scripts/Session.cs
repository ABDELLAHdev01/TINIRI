using System.Collections.Generic;

namespace Tiniri;

/// <summary>State shared between the Login and GameWorld scenes.</summary>
public static class Session
{
    public static string Host = "localhost:8080";
    public static string HttpBase => $"http://{Host}";
    public static string WsUrl => $"ws://{Host}/ws";

    public static string Token = "";
    public static string Username = "";

    public static long CharacterId;
    public static string CharacterName = "";
    public static string Faction = "";
    public static string Mastery = "";
    public static string Zone = "medina_plaza";
    public static List<string> SkillIds = new();
}
