package Homework_9;

public sealed interface FutureResult<T> {
    
    record Success<T>(T value) implements FutureResult<T> {
    }
    
    // Nothing в Java нет, поэтому пишем T даже если тут на самом деле Nothing
    record Failure<T>(Throwable error) implements FutureResult<T> {
    }
}
