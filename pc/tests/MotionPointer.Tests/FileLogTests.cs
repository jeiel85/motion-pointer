using MotionPointer.Diagnostics;

namespace MotionPointer.Tests;

public sealed class FileLogTests : IDisposable
{
    private readonly string _directory = Path.Combine(Path.GetTempPath(), "motion-pointer-tests", Guid.NewGuid().ToString("N"));

    public void Dispose()
    {
        if (Directory.Exists(_directory))
        {
            Directory.Delete(_directory, recursive: true);
        }
    }

    [Fact]
    public void Appends_lines_across_runs()
    {
        using (var log = FileLog.Open(_directory))
        {
            Assert.True(log.Write("첫 실행"));
        }

        using (var log = FileLog.Open(_directory))
        {
            Assert.True(log.Write("둘째 실행"));
        }

        Assert.Equal(["첫 실행", "둘째 실행"], File.ReadAllLines(Path.Combine(_directory, FileLog.FileName)));
    }

    [Fact]
    public void Oversized_log_is_rotated_on_open()
    {
        Directory.CreateDirectory(_directory);
        var path = Path.Combine(_directory, FileLog.FileName);
        File.WriteAllText(path, new string('x', (int)FileLog.MaxBytes + 1));

        using (var log = FileLog.Open(_directory))
        {
            log.Write("새 기록");
        }

        Assert.Equal(["새 기록"], File.ReadAllLines(path));
        Assert.Equal(FileLog.MaxBytes + 1, new FileInfo(Path.Combine(_directory, FileLog.OldFileName)).Length);
    }

    [Fact]
    public void Writing_after_dispose_reports_failure_without_throwing()
    {
        var log = FileLog.Open(_directory);
        log.Dispose();
        Assert.False(log.Write("닫힌 뒤"));
    }
}
