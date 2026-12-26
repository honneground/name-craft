# Makes the key that signs the Android app and stores it in the secrets of the GitHub repository.
# Run it yourself, on Windows. The password is random and never shown: it is kept in the Windows Credential Manager.
#   android_signing_key.ps1                 make the key, or upload the existing one again
#   android_signing_key.ps1 -CopyPassword   put the password on the clipboard, to back it up
param(
    [string]$Keystore = "$HOME\namecraft-release.keystore",
    [string]$Credential = 'Name Craft Android signing key',
    [switch]$CopyPassword,
    [switch]$Rehearse   # do everything except the upload
)
$ErrorActionPreference = 'Stop'
$OutputEncoding = New-Object System.Text.ASCIIEncoding   # no byte order mark in front of the secrets
$alias = 'namecraft'
$repo = 'honneground/name-craft'

Add-Type -TypeDefinition @'
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;

public static class SigningKeyVault {
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    struct Entry {
        public int Flags, Type;
        public string Target, Comment;
        public long LastWritten;
        public int Size;
        public IntPtr Blob;
        public int Persist, AttributeCount;
        public IntPtr Attributes;
        public string Alias, User;
    }

    [DllImport("advapi32", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern bool CredWriteW(ref Entry entry, int flags);
    [DllImport("advapi32", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern bool CredReadW(string target, int type, int flags, out IntPtr entry);
    [DllImport("advapi32")]
    static extern void CredFree(IntPtr entry);

    public static void Save(string target, string user, string password) {
        var blob = Marshal.StringToHGlobalUni(password);
        try {
            // Type 1: generic. Persist 2: on this computer, for this user.
            var entry = new Entry { Type = 1, Target = target, User = user, Blob = blob, Size = password.Length * 2, Persist = 2 };
            if (!CredWriteW(ref entry, 0)) throw new Win32Exception();
        } finally { Marshal.ZeroFreeGlobalAllocUnicode(blob); }
    }

    public static string Load(string target) {
        IntPtr found;
        if (!CredReadW(target, 1, 0, out found)) {
            if (Marshal.GetLastWin32Error() == 1168) return null;   // no such entry
            throw new Win32Exception();
        }
        try {
            var entry = (Entry)Marshal.PtrToStructure(found, typeof(Entry));
            return Marshal.PtrToStringUni(entry.Blob, entry.Size / 2);
        } finally { CredFree(found); }
    }
}
'@

function New-RandomPassword {
    $letters = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789-_'
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $byte = New-Object byte[] 1
    $result = ''
    while ($result.Length -lt 28) {
        $random.GetBytes($byte)
        # Leaving out the last few values gives every letter the same chance.
        if ($byte[0] -lt 256 - (256 % $letters.Length)) { $result += $letters[$byte[0] % $letters.Length] }
    }
    $result
}

function Set-RepoSecret([string]$Name, [string]$Value) {
    if ($Rehearse) { $Value | gh secret set $Name --repo $repo --no-store | Out-Null }
    else { $Value | gh secret set $Name --repo $repo }
    if ($LASTEXITCODE -ne 0) { throw "GitHub did not take $Name" }
}

try {
    $password = [SigningKeyVault]::Load($Credential)

    if ($CopyPassword) {
        if (-not $password) { throw 'There is no saved password' }
        Set-Clipboard -Value $password
        Write-Host 'The password is on the clipboard. Save it, then copy something else.' -ForegroundColor Green
        return
    }

    $exists = Test-Path -LiteralPath $Keystore
    if (-not $password) {
        if ($exists) { throw "$Keystore exists, but its password is not saved on this computer" }
        [SigningKeyVault]::Save($Credential, $alias, (New-RandomPassword))
        $password = [SigningKeyVault]::Load($Credential)
        if (-not $password) { throw 'Windows did not save the password' }
    }

    $env:NC_STOREPASS = $password
    if (-not $exists) {
        keytool -genkeypair -keystore $Keystore -alias $alias -keyalg RSA -keysize 4096 -validity 10000 -dname 'CN=Name Craft' -storepass:env NC_STOREPASS
        if ($LASTEXITCODE -ne 0) { throw 'The key could not be made' }
    }
    $details = keytool '-J-Duser.language=en' -list -v -keystore $Keystore -alias $alias -storepass:env NC_STOREPASS
    if ($LASTEXITCODE -ne 0) { throw 'The saved password does not open the key' }
    Remove-Item Env:NC_STOREPASS
    $fingerprint = ($details | Select-String 'SHA256:\s*(\S+)' | Select-Object -First 1).Matches[0].Groups[1].Value

    Set-RepoSecret 'ANDROID_KEYSTORE_BASE64' ([Convert]::ToBase64String([IO.File]::ReadAllBytes($Keystore)))
    Set-RepoSecret 'ANDROID_KEYSTORE_PASSWORD' $password
    Set-RepoSecret 'ANDROID_KEY_ALIAS' $alias

    Write-Host "DONE  $Keystore" -ForegroundColor Green
    Write-Host "SHA256 $fingerprint"
} catch {
    Write-Host "FAILED  $($_.Exception.Message)" -ForegroundColor Red
    exit 1
} finally {
    Remove-Item Env:NC_STOREPASS -ErrorAction SilentlyContinue
    $password = $null
}
