package com.example.cpre388proj2.FileSync;

public interface ResultCallback<T> {
    void onSuccess(T result);
    void onError(Exception e);
}

