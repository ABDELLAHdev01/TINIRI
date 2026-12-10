using System;
using System.Collections.Generic;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Threading.Tasks;

namespace Tiniri;

public record AuthResult(long AccountId, string Username, string Token);

public record CharacterDto(long Id, string Name, string Faction, string FactionName, string Mastery,
    int Level, long Xp, string ZoneId, int Hp, int MaxHp, List<string> Skills);

public class ApiException : Exception
{
    public ApiException(string message) : base(message) { }
}

/// <summary>Thin REST client for /api/auth and /api/characters.</summary>
public static class ApiClient
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(10) };
    private static readonly JsonSerializerOptions Json = new() { PropertyNameCaseInsensitive = true };

    public static Task<AuthResult> RegisterAsync(string user, string pass) =>
        PostAsync<AuthResult>("/api/auth/register", new { username = user, password = pass }, auth: false);

    public static Task<AuthResult> LoginAsync(string user, string pass) =>
        PostAsync<AuthResult>("/api/auth/login", new { username = user, password = pass }, auth: false);

    public static Task<List<CharacterDto>> ListCharactersAsync() =>
        SendAsync<List<CharacterDto>>(HttpMethod.Get, "/api/characters", null, auth: true);

    public static Task<CharacterDto> CreateCharacterAsync(string name, string faction, string mastery) =>
        PostAsync<CharacterDto>("/api/characters", new { name, faction, mastery }, auth: true);

    private static Task<T> PostAsync<T>(string path, object body, bool auth) =>
        SendAsync<T>(HttpMethod.Post, path, body, auth);

    private static async Task<T> SendAsync<T>(HttpMethod method, string path, object? body, bool auth)
    {
        using var request = new HttpRequestMessage(method, Session.HttpBase + path);
        if (auth)
        {
            request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", Session.Token);
        }
        if (body != null)
        {
            request.Content = new StringContent(JsonSerializer.Serialize(body), Encoding.UTF8, "application/json");
        }

        HttpResponseMessage response;
        try
        {
            response = await Http.SendAsync(request);
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException)
        {
            throw new ApiException($"Cannot reach server at {Session.HttpBase}");
        }

        string text = await response.Content.ReadAsStringAsync();
        if (!response.IsSuccessStatusCode)
        {
            throw new ApiException(ExtractMessage(text) ?? $"HTTP {(int)response.StatusCode}");
        }
        return JsonSerializer.Deserialize<T>(text, Json) ?? throw new ApiException("Empty response");
    }

    private static string? ExtractMessage(string text)
    {
        try
        {
            using var doc = JsonDocument.Parse(text);
            foreach (var key in new[] { "message", "detail", "error" })
            {
                if (doc.RootElement.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.String
                    && !string.IsNullOrWhiteSpace(v.GetString()))
                {
                    return v.GetString();
                }
            }
        }
        catch (JsonException)
        {
        }
        return null;
    }
}
