using System.Text;

namespace MotionPointer.Diagnostics;

/// <summary>
/// 콘솔에 찍는 진단 로그를 파일에도 남긴다. 사용자가 겪은 연결 문제를 콘솔 창을 닫은 뒤에도 확인할 수 있게 한다.
/// 시작할 때 파일이 <see cref="MaxBytes"/>를 넘었으면 <c>.old.log</c>로 한 번 돌려 둔다(최대 두 파일).
/// 여러 스레드(연결·단축키)에서 쓰므로 잠금으로 직렬화한다.
/// </summary>
internal sealed class FileLog : IDisposable
{
    public const long MaxBytes = 1_000_000;
    public const string FileName = "motion-pointer.log";
    public const string OldFileName = "motion-pointer.old.log";

    private readonly object _gate = new();
    private StreamWriter? _writer;

    private FileLog(string path, StreamWriter writer)
    {
        FilePath = path;
        _writer = writer;
    }

    public string FilePath { get; }

    /// <summary>쓰기 실패 등으로 로그를 끈 이유. 정상이면 null.</summary>
    public string? Failure { get; private set; }

    /// <summary>기본 위치: %LOCALAPPDATA%\MotionPointer\logs</summary>
    public static string DefaultDirectory =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "MotionPointer", "logs");

    /// <exception cref="IOException">폴더·파일을 열 수 없을 때</exception>
    /// <exception cref="UnauthorizedAccessException">권한이 없을 때</exception>
    public static FileLog Open(string directory)
    {
        Directory.CreateDirectory(directory);
        var path = Path.Combine(directory, FileName);
        var info = new FileInfo(path);
        if (info.Exists && info.Length > MaxBytes)
        {
            File.Move(path, Path.Combine(directory, OldFileName), overwrite: true);
        }

        var stream = new FileStream(path, FileMode.Append, FileAccess.Write, FileShare.ReadWrite | FileShare.Delete);
        var writer = new StreamWriter(stream, new UTF8Encoding(encoderShouldEmitUTF8Identifier: false)) { AutoFlush = true };
        return new FileLog(path, writer);
    }

    /// <summary>
    /// 한 줄을 쓴다. 쓰기에 실패하면(디스크 가득 참 등) 로그 파일을 닫고 <see cref="Failure"/>에 이유를 남긴 뒤 false를 돌려준다.
    /// 로그 실패가 앱 동작을 멈추면 안 되므로 예외를 던지지 않는다.
    /// </summary>
    public bool Write(string line)
    {
        lock (_gate)
        {
            if (_writer is null)
            {
                return false;
            }

            try
            {
                _writer.WriteLine(line);
                return true;
            }
            catch (Exception ex) when (ex is IOException or ObjectDisposedException)
            {
                Failure = ex.Message;
                var failed = _writer;
                _writer = null;
                try
                {
                    failed.Dispose();
                }
                catch (IOException)
                {
                    // 실패 이유는 이미 Failure에 남겼다. 닫으면서 남은 버퍼를 못 써도 더 할 수 있는 일이 없다.
                }

                return false;
            }
        }
    }

    public void Dispose()
    {
        lock (_gate)
        {
            _writer?.Dispose();
            _writer = null;
        }
    }
}
