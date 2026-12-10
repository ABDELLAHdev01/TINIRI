using System.Text.Json;

namespace Tiniri;

/// <summary>JSON accessors that tolerate missing properties.</summary>
public static class JsonExt
{
    public static double D(this JsonElement e, string name, double def = 0)
        => e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetDouble() : def;

    public static int I(this JsonElement e, string name, int def = 0)
        => e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.Number ? (int)v.GetDouble() : def;

    public static long L(this JsonElement e, string name, long def = 0)
        => e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetInt64() : def;

    public static string S(this JsonElement e, string name, string def = "")
        => e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() ?? def : def;

    public static bool B(this JsonElement e, string name, bool def = false)
        => e.TryGetProperty(name, out var v) && (v.ValueKind == JsonValueKind.True || v.ValueKind == JsonValueKind.False)
            ? v.GetBoolean() : def;
}
