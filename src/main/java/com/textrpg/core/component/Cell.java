package com.textrpg.core.component;

/**
 * 一个格坐标。
 * <p>
 * 只在"有网格的空间"里才有意义。没有网格的空间（比如整块地域）不关心坐标。
 * <p>
 * 坐标原点是左上角 (0,0)，x 向右、y 向下。距离用切比雪夫：
 * 对角相邻算 1，这样"周围 8 格"都是距离 1，符合直觉。
 */
public record Cell(int x, int y) {}
