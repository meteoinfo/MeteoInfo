# coding=utf-8
# -----------------------------------------------------
# Author: Yaqiang Wang
# Date: 2014-12-26
# Purpose: MeteoInfoLab plot module
# Note: Jython
# -----------------------------------------------------

from javax.swing import WindowConstants
from org.meteoinfo.chart import Location, GLChartPanel
from org.meteoinfo.chart.form import ChartForm
from org.meteoinfo.chart.axes import JOGLUtil
from org.meteoinfo.chart.plot import Plot2D, Plot3D
from org.meteoinfo.chart.geo import MapPlot
from org.meteoinfo.geometry.legend import LegendManage, LegendScheme, LegendType
from org.meteoinfo.geometry import GeometryType
from org.meteoinfo.image import AnimatedGifEncoder

import datetime
import os
import functools
import mipylib.migl as migl
import mipylib.miutil as miutil
from mipylib.numeric.core import NDArray
import plotutil
from ._axes import Axes, MapAxes, EarthAxes, PolarAxes
from ._axes3d import Axes3D
from ._axes2d import PolarAxes2D
from ._figure2d import Figure2D
from ._figure import Figure
from ._mapaxes import MapAxes2D
import docstring

## Global ##
batchmode = False
g_figure = None
g_axes = None

__all__ = [
    'annotate', 'antialias', 'arrow', 'arrowline', 'axes', 'axes3d', 'axes3dgl', 'axesm', 'caxes', 'axis',
    'axism', 'bar', 'bar3', 'barh', 'barbs', 'barbsm', 'bgcolor', 'box', 'boxplot', 'windrose', 'cla',
    'clabel', 'clc', 'clear', 'clf', 'cll', 'cloudspec', 'colorbar', 'contour', 'contour3', 'contourf',
    'contourfm', 'contourm', 'contourfslice', 'contourslice', 'delfig', 'draw', 'draw_if_interactive',
    'errorbar', 'figure', 'glfigure', 'figsize', 'patch', 'patch3', 'rectangle', 'fill', 'fill3', 'fill_between',
    'fill_betweenx', 'fimplicit3', 'webmap', 'gca', 'gcf', 'gc_collect', 'geoshow', 'get_figure',
    'gifaddframe', 'gifanimation', 'giffinish', 'grid', 'gridshow', 'gridshowm', 'hist', 'imshow',
    'imshowm', 'invert_xaxis', 'invert_yaxis', 'isosurface', 'legend', 'left_title', 'lighting', 'loglog',
    'makecolors', 'makelegend','makemarkers',
    'makesymbolspec', 'masklayer', 'material', 'mesh', 'meshc', 'minorticks_on', 'minorticks_off', 'model', 'particles', 'pcolor', 'pcolorm',
    'pie', 'plot', 'plot3', 'plotm', 'polaraxes', 'quiver', 'quiver3', 'quiverkey', 'quiverm', 'readlegend',
    'right_title', 'refresh', 'savefig', 'savefig_jpeg', 'scatter', 'scatter3', 'scatterm', 'semilogx',
    'semilogy', 'show', 'slice3', 'stationmodel', 'stem', 'stem3', 'step', 'streamplot', 'streamplot3',
    'streamplotm', 'streamslice', 'stretch_to_fill', 'subplot', 'subplots', 'suptitle', 'supxlabel', 'supylabel', 'surf',
    'surfc', 'taylor_diagram', 'text', 'text3', 'title', 'trisurf', 'twinx', 'twiny', 'view', 'violinplot',
    'volumeplot', 'weatherspec', 'xaxis', 'xlabel', 'xlim', 'xinverted', 'xreverse', 'xscale', 'xticks', 'yaxis', 'ylabel',
    'ylim', 'yinverted', 'yreverse', 'yscale', 'yticks', 'zaxis', 'zlabel', 'zlim', 'zticks', 'interactive', 'set_interactive',
    'render_mode'
]


def _copy_docstring_and_deprecators(method, func=None):
    if func is None:
        return functools.partial(_copy_docstring_and_deprecators, method)
    decorators = [docstring.copy(method)]
    while getattr(method, "__wrapped__", None) is not None:
        method = method.__wrapped__
    for decorator in decorators[::-1]:
        func = decorator(func)
    return func


def interactive():
    return migl.interactive

def set_interactive(val):
    """
    Set interactive mode or not.

    :param val: (*bool*) Interactive mode or not.
    """
    migl.interactive = val
    if g_figure is not None:
        g_figure.interactive = val

def gcf():
    """
    Get current figure.

    :return: Current figure.
    """
    return g_figure


def gca():
    """
    Get current axes

    :return: Current axes
    """
    return g_axes


def figsize():
    """
    Get current figure size.
    
    :returns: Figure width and height.    
    """
    if g_figure is None:
        return None
    else:
        width = g_figure.getFigureWidth()
        height = g_figure.getFigureHeight()
        return width, height


def draw_if_interactive():
    """
    Draw current figure if is interactive model.
    """
    if migl.interactive:
        g_figure.paintGraphics()


def draw():
    """
    Draw the current figure.
    """
    g_figure.paintGraphics()


@_copy_docstring_and_deprecators(Axes.plot)
def plot(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    return g_axes.plot(*args, **kwargs)


@_copy_docstring_and_deprecators(Axes.step)
def step(x, y, *args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.step(x, y, *args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.plot3)
def plot3(x, y, z, *args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.plot3(x, y, z, *args, **kwargs)
    draw_if_interactive()
    return r


def _is_cartesian_axes(ax):
    #The JOGL Axes is also used for 2-D cartesian plots even though its
    #axestype reports '3d' (one GL axis serves both frame sides in 2-D).
    if isinstance(ax, (MapAxes, EarthAxes, PolarAxes)):
        return False
    return isinstance(ax, Axes) or ax.axestype == 'cartesian'


@_copy_docstring_and_deprecators(Axes.semilogy)
def semilogy(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if not _is_cartesian_axes(g_axes):
            g_axes = axes()

    r = g_axes.semilogy(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.semilogx)
def semilogx(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if not _is_cartesian_axes(g_axes):
            g_axes = axes()

    r = g_axes.semilogx(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.loglog)
def loglog(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if not _is_cartesian_axes(g_axes):
            g_axes = axes()

    r = g_axes.loglog(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.errorbar)
def errorbar(x, y, yerr=None, xerr=None, fmt='', ecolor=None, elinewidth=None, capsize=None,
             **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.errorbar(x, y, yerr, xerr, fmt, ecolor, elinewidth, capsize, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.bar)
def bar(x, height, width=0.8, bottom=None, align='center', data=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.bar(x, height, width, bottom, align, data, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.bar3)
def bar3(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.bar3(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.barh)
def barh(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.barh(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.hist)
def hist(x, bins=10, density=False, cumulative=False,
         rwidth=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.hist(x, bins, density, cumulative,
                    rwidth, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.stem)
def stem(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.stem(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.stem)
def stem3(x, y, z, s=8, c='b', marker='o', alpha=None, linewidth=None,
          verts=None, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.stem(x, y, z, s, c, marker, alpha, linewidth, verts, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.scatter)
def scatter(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    return g_axes.scatter(*args, **kwargs)


@_copy_docstring_and_deprecators(Axes.scatter3)
def scatter3(x, y, z, s=8, c='b', marker='o', **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    return g_axes.scatter3(x, y, z, s, c, marker, **kwargs)


@_copy_docstring_and_deprecators(Axes.arrow)
def arrow(x, y, dx, dy, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.arrow(x, y, dx, dy, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.arrowline)
def arrowline(x, y, dx=0, dy=0, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.arrowline(x, y, dx, dy, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.annotate)
def annotate(s, xy, *args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.annotate(s, xy, *args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.fill)
def fill(x, y, color=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.fill(x, y, color, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.fill3)
def fill3(x, y, z, color=None, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.fill3(x, y, z, color, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.patch)
def patch(x, y=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.patch(x, y, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.patch3)
def patch3(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.patch3(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.rectangle)
def rectangle(position, curvature=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.rectangle(position, curvature, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.fill_between)
def fill_between(x, y1, y2=0, where=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.fill_between(x, y1, y2, where, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.fill_betweenx)
def fill_betweenx(y, x1, x2=0, where=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.fill_betweenx(y, x1, x2, where, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.pie)
def pie(x, explode=None, labels=None, colors=None, autopct=None, pctdistance=0.6, shadow=False,
        labeldistance=1.1, startangle=0, radius=None, wedgeprops=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    #A new figure has no current axes; do not draw into an axes of another figure.
    if not g_axes is None and getattr(g_axes, 'figure', None) is not g_figure:
        g_axes = None

    if g_axes is None:
        #A pie chart needs pie aware axes so the label texts can be rendered.
        if isinstance(g_figure, Figure2D):
            g_axes = axes2d()
        else:
            g_axes = polaraxes()
    else:
        #Use the current axes (including subplot axes of a JOGL figure), so the
        #pie is drawn on the axes selected by subplot()/caxes(). Only a real 3D
        #axes is replaced by a pie aware axes.
        if g_axes.ndim == 3:
            g_axes = polaraxes()

    r = g_axes.pie(x, explode, labels, colors, autopct, pctdistance, shadow,
                   labeldistance, startangle, radius, wedgeprops, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.boxplot)
def boxplot(x, sym=None, vert=True, positions=None, widths=None, color=None, showcaps=True, showfliers=True,
            showmeans=False, showmedians=True, meanline=False, medianline=True, boxprops=None,
            medianprops=None, meanprops=None, whiskerprops=None, capprops=None, flierprops=None):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.boxplot(x, sym, vert, positions, widths, color, showcaps, showfliers, showmeans,
                       showmedians, meanline, medianline, boxprops, medianprops, meanprops, whiskerprops, capprops,
                       flierprops)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.violinplot)
def violinplot(dataset, positions=None, widths=0.5, boxwidth=0.01, boxprops=None, \
               whiskerprops=None, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.ndim == 3:
            g_axes = axes()

    r = g_axes.violinplot(dataset, positions, widths, boxwidth, boxprops, whiskerprops, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(PolarAxes2D.windrose)
def windrose(wd, ws, nwdbins=16, wsbins=None, degree=True, colors=None, cmap='matlab_jet', \
             alpha=0.7, rmax=None, rtickloc=None, rticks=None, rlabelpos=60, xticks=None, **kwargs):
    bottom = kwargs.pop('bottom', None)
    global g_axes
    if not g_axes is None and getattr(g_axes, 'figure', None) is not g_figure:
        g_axes = None
    if g_axes is None:
        g_axes = polaraxes(bottom=bottom)
    else:
        if not isinstance(g_axes, (PolarAxes, PolarAxes2D)):
            g_axes = polaraxes(bottom=bottom)

    bars = g_axes.windrose(wd, ws, nwdbins, wsbins, degree, colors, cmap, alpha,
                           rmax, rtickloc, rticks, rlabelpos, xticks, **kwargs)
    if bars is not None:
        draw_if_interactive()

    return g_axes, bars


def figure(opengl=True, facecolor='w', figsize=None, newfig=True, **kwargs):
    """
    Creates a figure.

    :param opengl: (*bool*) Optional, use opengl or not. Default is `True`.
    :param facecolor: (*Color*) Optional, fill color of the figure. Default is ``w`` (white) .
    :param figsize: (*list*) Optional, width and height of the figure such as ``[600, 400]`` .
        Default is ``None`` with changeable size same as *Figures* window.
    :param newfig: (*boolean*) Optional, if creates a new figure. Default is ``True`` .
    """
    global g_figure
    if opengl:
        g_figure = Figure(figsize, facecolor=facecolor, **kwargs)
    else:
        g_figure = Figure2D(figsize, facecolor=facecolor, **kwargs)
    #Remember whether the size was left to the figure window (figsize=None).
    g_figure._auto_figsize = figsize is None

    g_figure.interactive = migl.interactive
    if not batchmode:
        show(newfig)

    return g_figure


def glfigure(bgcolor='w', newfig=True, **kwargs):
    """
    Creates a figure.
    
    :param bgcolor: (*Color*) Optional, background color of the figure. Default is ``w`` (white) .
    :param newfig: (*boolean*) Optional, if creates a new figure. Default is ``True`` .
    """
    global g_figure
    g_figure = Figure(**kwargs)
    if batchmode:
        pass
    else:
        show(newfig)

    return g_figure


def get_figure():
    """
    Get figure object.
    
    :returns: (*Figure*) Figure object.
    """
    return g_figure


def show(newfig=True):
    if migl.milapp is None:
        if not batchmode:
            if isinstance(g_figure, Figure):
                panel = GLChartPanel(g_figure, g_figure.width, g_figure.height)
                g_figure._set_panel(panel)
            else:
                panel = g_figure
            form = ChartForm(panel)
            panel.paintGraphics()
            form.setSize(600, 500)
            form.setLocationRelativeTo(None)
            form.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE)
            form.setVisible(True)
    else:
        figureDock = migl.milapp.getFigureDock()
        if newfig:
            try:
                panel = figureDock.addFigure(g_figure)
            except TypeError:
                panel = GLChartPanel(g_figure, g_figure.width, g_figure.height)
                figureDock.addFigure(panel)
        else:
            if figureDock.getCurrentFigure() is None:
                try:
                    panel = figureDock.addFigure(g_figure)
                except TypeError:
                    panel = GLChartPanel(g_figure, g_figure.width, g_figure.height)
                    figureDock.addFigure(panel)
            else:
                #Reuse the current figure window: the new figure model is
                #shown in a panel that replaces the current tab content, so
                #`newfig=False` redraws in the same window instead of opening
                #another one. Without this the new figure is never displayed
                #and draw() keeps painting the previous one.
                current = figureDock.getCurrentFigure()
                if isinstance(g_figure, Figure):
                    if getattr(g_figure, '_auto_figsize', False):
                        #No explicit figsize: adopt the current window area.
                        #GLChartPanel(chart) has no fixed chartSize, so the
                        #figure keeps following the window when it is resized.
                        windowWidth = current.getWidth()
                        windowHeight = current.getHeight()
                        parent = current.getParent()
                        if parent is not None:
                            windowWidth = max(windowWidth, parent.getWidth())
                            windowHeight = max(windowHeight, parent.getHeight())
                        g_figure._width = windowWidth
                        g_figure._height = windowHeight
                        panel = GLChartPanel(g_figure)
                        panel.setSize(windowWidth, windowHeight)
                    else:
                        panel = GLChartPanel(g_figure, g_figure.width, g_figure.height)
                else:
                    panel = g_figure
                figureDock.setCurrentFigure(panel)
        if isinstance(g_figure, Figure) and panel is not None:
            g_figure._set_panel(panel)


# Set figure background color
def bgcolor(color):
    """
    Set figure background color
    
    :param color: (*Color*) Background color    
    """
    chart = g_figure.getChart()
    chart.setBackground(plotutil.getcolor(color))
    draw_if_interactive()


def caxes(ax=None):
    """
    Set or get current axes.
    
    :param ax: (*Axes or int*) The axes to be set as current axes. Is None, get current
        axes.
    """
    global g_axes
    chart = g_figure.getChart()
    if isinstance(ax, int):
        if g_figure is None:
            figure()

        g_axes = __get_axes(chart, ax)
        chart.setCurrentPlot(ax - 1)
    elif ax is not None:
        g_axes = ax
        chart.setCurrentPlot(chart.getPlotIndex(ax._axes))
    return g_axes


def subplot(nrows, ncols, plot_number, **kwargs):
    """
    Returen a subplot axes positioned by the given grid definition.
    
    :param nrows, nrows: (*int*) Whree *nrows* and *ncols* are used to notionally spli the 
        figure into ``nrows * ncols`` sub-axes.
    :param plot_number: (*int) Is used to identify the particular subplot that this function
        is to create within the notional gird. It starts at 1, increments across rows first
        and has a maximum of ``nrows * ncols`` .
    :param axestype: (*string*) Axes type [axes | 3d | map | polar].
    
    :returns: Current axes specified by ``plot_number`` .
    """
    if g_figure is None:
        figure()

    global g_axes
    g_axes = g_figure.subplot(nrows, ncols, plot_number, **kwargs)

    return g_axes


def subplots(nrows=1, ncols=1, position=None, sharex=False, sharey=False,
             wspace=None, hspace=None, axestype='Axes', **kwargs):
    """
    Create a figure and a set of subplots.
    
    :param nrows: (*int*) Number of rows.
    :param ncols: (*int*) Number of cols.
    :param position: (*list*) All axes' position specified by *position=* [left, bottom, width
        height] in normalized (0, 1) units. Default is [0,0,1,1].
    :param sharex: (*boolean*) If share x axis.
    :param sharey: (*boolean*) If share y axis.
    :param subplot_kw: (*dict*) Subplot key words.
    :param wspace: (*float*) The amount of width reserved for blank space between subplots,
        expressed as a fraction of the average axis width.
    :param hspace: (*float*) The amount of height reserved for blank space between subplots,
        expressed as a fraction of the average axis height.
    :param axestype: (*string*) Axes type [axes | 3d | map | polar].
    
    :returns: The figure and the axes tuple.
    """
    global g_figure
    if g_figure is None:
        figure()

    axs = g_figure.subplots(nrows, ncols, position, sharex, sharey, \
                            wspace, hspace, axestype, **kwargs)

    global g_axes
    if isinstance(axs[0], tuple):
        g_axes = axs[0][0]
    else:
        g_axes = axs[0]
    return g_figure, axs


def currentplot(plot_number):
    if g_figure is None:
        figure()

    global g_axes
    chart = g_figure.getChart()
    g_axes = __get_axes(chart, plot_number)
    chart.setCurrentPlot(plot_number - 1)

    return plot


def __get_axes(chart, idx):
    ax = chart.getPlot(idx)
    if isinstance(ax, Plot2D):
        ax = Axes(ax)
    elif isinstance(ax, MapPlot):
        ax = MapAxes2D(ax)
    elif isinstance(ax, PolarAxes):
        ax = PolarAxes2D(ax)
    elif isinstance(ax, Plot3D):
        ax = Plot3D(ax)
    return ax


def axes(*args, **kwargs):
    """
    Add an axes to the figure.
    
    :param position: (*list*) Optional, axes position specified by *position=* [left, bottom, width
        height] in normalized (0, 1) units. Default is [0.13, 0.11, 0.775, 0.815].
    :param units: (*string*) Optional, units of the position ['normalized' | 'pixels']. A pixel
        position is measured from the bottom left corner of the figure, so a fixed size axes can
        be placed at a point given by `data2pixel`.
    :param outerposition: (*list*) Optional, axes size and location, including labels and margin.
    :param polar: (*boolean*) Optional, create a polar axes or not. Default is ``False`` .
    :param aspect: (*string*) ['equal' | 'auto'] or a number. If a number the ratio of x-unit/y-unit in screen-space.
        Default is 'auto'.
    :param bgcolor: (*Color*) Optional, axes background color.
    :param axis: (*boolean*) Optional, set all axis visible or not. Default is ``True`` .
    :param axison: (*boolean*) Optional, the map axes name of *axis* .
    :param frameon: (*boolean*) Optional, draw the axes box frame or not. Default is ``None``
        with the frame state kept unchanged.
    :param bottomaxis: (*boolean*) Optional, set bottom axis visible or not. Default is ``True`` .
    :param leftaxis: (*boolean*) Optional, set left axis visible or not. Default is ``True`` .
    :param topaxis: (*boolean*) Optional, set top axis visible or not. Default is ``True`` .
    :param rightaxis: (*boolean*) Optional, set right axis visible or not. Default is ``True`` .
    :param xaxistype: (*string*) Optional, set x axis type as 'normal', 'lon', 'lat' or 'time'.
    :param xinvert: (*boolean*) Optional, set x axis inverted or not. Default is ``False`` .
    :param yinvert: (*boolean*) Optional, set y axis inverted or not. Default is ``False`` .
    
    :returns: The axes.
    """
    #return axes2d(*args, **kwargs)
    if kwargs.pop('polar', False):
        return polaraxes(*args, **kwargs)
    return axes3d(*args, **kwargs)


def axes2d(*args, **kwargs):
    """
    Add an axes to the figure.

    :param position: (*list*) Optional, axes position specified by *position=* [left, bottom, width
        height] in normalized (0, 1) units. Default is [0.13, 0.11, 0.775, 0.815].
    :param outerposition: (*list*) Optional, axes size and location, including labels and margin.
    :param aspect: (*string*) ['equal' | 'auto'] or a number. If a number the ratio of x-unit/y-unit in screen-space.
        Default is 'auto'.
    :param bgcolor: (*Color*) Optional, axes background color.
    :param axis: (*boolean*) Optional, set all axis visible or not. Default is ``True`` .
    :param bottomaxis: (*boolean*) Optional, set bottom axis visible or not. Default is ``True`` .
    :param leftaxis: (*boolean*) Optional, set left axis visible or not. Default is ``True`` .
    :param topaxis: (*boolean*) Optional, set top axis visible or not. Default is ``True`` .
    :param rightaxis: (*boolean*) Optional, set right axis visible or not. Default is ``True`` .
    :param xaxistype: (*string*) Optional, set x axis type as 'normal', 'lon', 'lat' or 'time'.
    :param xinvert: (*boolean*) Optional, set x axis inverted or not. Default is ``False`` .
    :param yinvert: (*boolean*) Optional, set y axis inverted or not. Default is ``False`` .

    :returns: The axes.
    """
    global g_axes

    if g_figure is None:
        figure()

    ax = g_figure.add_axes(*args, **kwargs)

    g_axes = ax
    draw_if_interactive()
    return ax


def axesm(*args, **kwargs):
    """
    Add a map axes to the figure.
    
    :param projection: (*ProjectionInfo*) Optional, map projection, default is longlat projection.
    :param position: (*list*) Optional, axes position specified by *position=* [left, bottom, width
        height] in normalized (0, 1) units. Default is [0.13, 0.11, 0.775, 0.815].
    :param units: (*string*) Optional, units of the position ['normalized' | 'pixels'].
    :param bgcolor: (*Color*) Optional, axes background color.
    :param axis: (*boolean*) Optional, set all axis visible or not. Default is ``True`` .
    :param axison: (*boolean*) Optional, show the axis lines and tick labels or not. Default is
        ``True`` .
    :param bottomaxis: (*boolean*) Optional, set bottom axis visible or not. Default is ``True`` .
    :param leftaxis: (*boolean*) Optional, set left axis visible or not. Default is ``True`` .
    :param topaxis: (*boolean*) Optional, set top axis visible or not. Default is ``True`` .
    :param rightaxis: (*boolean*) Optional, set right axis visible or not. Default is ``True`` .
    :param xyscale: (*int*) Optional, set scale of x and y axis, default is 1. It is only
        valid in longlat projection.
    :param frameon: (*boolean*) Optional, set the plot box frame visible or not. Default is
        ``None`` with the frame state kept unchanged.
    :param tickfontname: (*string*) Optional, set axis tick labels font name. Default is ``Arial`` .
    :param tickfontsize: (*int*) Optional, set axis tick labels font size. Default is 14.
    :param tickbold: (*boolean*) Optional, set axis tick labels font bold or not. Default is ``False`` .
    
    :returns: The map axes.
    """
    #kwargs['axestype'] = 'map'
    #return axes2d(*args, **kwargs)
    return axes3d_map(*args, **kwargs)


def axes3d(*args, **kwargs):
    """
    Add an axes to the figure.
    
    :param position: (*list*) Optional, axes position specified by *position=* [left, bottom, width
        height] in normalized (0, 1) units. Default is [0.13, 0.11, 0.775, 0.815].
    :param outerposition: (*list*) Optional, axes size and location, including labels and margin.
    :param projection: (*str or ProjectionInfo*) If ``earth``, 3D earth axes will be created. If a
        ``ProjectionInfo``, 3D map axes will be created. Default is ``None`` with normal 3D axes.
    :param opengl: (*bool*) Using opengl backend or not. Default is ``True``.
    :param orthographic: (*bool*) Using orthographic or perspective view. Default is
        ``True``.
    :param stretch_to_fill: (*bool*) Stretch the 3D box to fill the axes area and
        recalculate its aspect while the camera rotates (MATLAB
        stretch-to-fill), or keep a fixed aspect like MATLAB ``axis vis3d``.
        Default is ``True``.
    :param polar: (*bool*) Create a polar axes instead of a 3D axes. Default is ``False``.
    :param aspect: (*str*) ['equal' | 'xy_equal' | None]. Default is ``None``.
    :param bgcolor: (*color*) Background color. Default is white.
    :param fgcolor: (*color*) Foreground color. Default is black.
    :param clip_plane: (*bool*) Clip plane in axes or not. Default is ``True``;
    :param axis: (*bool*) Draw axis or not. Default is ``True``.
    :param image: (*str*) Image file in ``map`` folder of the MeteoInfo. Only valid with 3D earth axes.
    
    :returns: The axes.
    """
    if kwargs.pop('polar', False):
        return polaraxes(*args, **kwargs)

    opengl = kwargs.pop('opengl', True)
    if opengl:
        projection = kwargs.get('projection', None)
        if projection is None:
            earth = kwargs.pop('earth', False)
            if earth:
                projection = 'earth'

        if projection is None:
            return axes3dgl(*args, **kwargs)
        elif projection == 'earth':
            return axes3d_earth(*args, **kwargs)
        else:
            return axes3d_map(*args, **kwargs)
    else:
        kwargs['axestype'] = '3d'
        kwargs['opengl'] = False
        return axes(*args, **kwargs)


def axes3dgl(*args, **kwargs):
    """
    Add a 3d axes with JOGL to the figure.

    :param polar: (*bool*) Create a polar axes instead of a 3D axes. Default is ``False``.

    :returns: The axes.
    """
    if kwargs.pop('polar', False):
        return polaraxes(*args, **kwargs)

    global g_axes

    ax = Axes(*args, **kwargs)
    g_axes = ax

    if g_figure is None:
        figkwargs = dict(kwargs)
        figkwargs.pop('bgcolor', None)
        figkwargs.pop('facecolor', None)
        figure(**figkwargs)
    g_figure.add_axes(ax)

    draw_if_interactive()
    return ax


def polaraxes(*args, **kwargs):
    """
    Add a polar axes with JOGL to the figure.

    The axes uses a circular polar coordinate system: graphics are given as
    (angle, radius) coordinates with the angle in radians. Pie charts created
    with :func:`pie` are drawn as clean pie charts, and polar data plots show
    the circular frame, angular labels and the radial grid.

    :param position: (*list*) Optional, axes position specified by *position=* [left, bottom,
        width, height] in normalized (0, 1) units. Default is [0.13, 0.11, 0.71, 0.815].
    :param bottom: (*float*) Inner radius of the polar coordinate system, for example the
        calm wind circle of a wind rose. Default is 0.
    :param rmax: (*float*) Maximum radius of the polar coordinate system.
    :param rtickloc: (*list of float*) Radial tick locations.
    :param rticks: (*list of string*) Radial tick labels.
    :param rlabelpos: (*float*) Angle in degree of the radial tick labels. Default is 22.5.
    :param rtickformat: (*string*) Radial tick format, ``''`` (number) or ``'%'`` (percentage).
    :param xtickloc: (*list of float*) Angular tick locations in degree.
    :param xticks: (*list of string*) Angular tick labels.
    :param grid: (*bool*) Draw the polar grid or not. Default is ``True``.
    :param polar_mode: (*bool*) Force the polar decorations on (``True``) or off (``False``).
        Default is ``None`` with automatic detection.
    :param bgcolor: (*color*) Axes background color.
    :param edgecolor: (*color*) Axes edge color.

    :returns: The polar axes.
    """
    global g_axes

    opengl = kwargs.pop('opengl', True)
    #A two dimensional figure uses the CPU rendered polar axes.
    if not opengl or isinstance(g_figure, Figure2D):
        if g_figure is None:
            figure(opengl=False)
        kwargs['polar'] = True
        return axes2d(*args, **kwargs)

    ax = PolarAxes(*args, **kwargs)
    g_axes = ax

    if g_figure is None:
        figkwargs = dict(kwargs)
        figkwargs.pop('bgcolor', None)
        figkwargs.pop('facecolor', None)
        figure(**figkwargs)
    g_figure.add_axes(ax)

    draw_if_interactive()
    return ax


def axes3d_map(*args, **kwargs):
    """
    Add a map 3d axes with JOGL to the figure.

    :returns: The axes.
    """
    global g_axes

    ax = MapAxes(*args, **kwargs)
    g_axes = ax

    if g_figure is None:
        figkwargs = dict(kwargs)
        figkwargs.pop('bgcolor', None)
        figkwargs.pop('facecolor', None)
        figure(**figkwargs)
    g_figure.add_axes(ax)

    draw_if_interactive()
    return ax


def axes3d_earth(*args, **kwargs):
    """
    Add an earth 3d axes with JOGL to the figure.

    :returns: The axes.
    """
    global g_axes

    ax = EarthAxes(*args, **kwargs)
    g_axes = ax

    if g_figure is None:
        if 'facecolor' not in kwargs.keys():
            kwargs['facecolor'] = 'k'
        figure(**kwargs)
    g_figure.add_axes(ax)

    draw_if_interactive()
    return ax


def twinx(ax):
    """
    Make a second axes that shares the x-axis. The new axes will overlay *ax*. The ticks 
    for *ax2* will be placed on the right, and the *ax2* instance is returned.
    
    :param ax: Existing axes.
    
    :returns: The second axes
    """
    ax2 = ax.twinx()
    g_figure._add_axes(ax2)
    global g_axes
    g_axes = ax2
    return ax2


def twiny(ax):
    """
    Make a second axes that shares the y-axis. The new axes will overlay *ax*. The ticks 
    for *ax2* will be placed on the top, and the *ax2* instance is returned.
    
    :param ax: Existing axes.
    
    :returns: The second axes
    """
    ax2 = ax.twiny()
    g_figure._add_axes(ax2)
    global g_axes
    g_axes = ax2
    return ax2


@_copy_docstring_and_deprecators(Axes.xaxis)
def xaxis(ax=None, **kwargs):
    if ax is None:
        ax = g_axes
    ax.xaxis(**kwargs)
    draw_if_interactive()


@_copy_docstring_and_deprecators(Axes.yaxis)
def yaxis(ax=None, **kwargs):
    if ax is None:
        ax = g_axes
    ax.yaxis(**kwargs)
    draw_if_interactive()


@_copy_docstring_and_deprecators(Axes3D.zaxis)
def zaxis(ax=None, **kwargs):
    if ax is None:
        ax = g_axes
    ax.zaxis(**kwargs)
    draw_if_interactive()


def box(ax=None, on=None):
    """
    Display axes outline or not.
    
    :param ax: The axes. Current axes is used if ax is None.
    :param on: (*boolean*) Box on or off. If on is None, toggle state.
    """
    if ax is None:
        ax = g_axes
    locs_all = [Location.LEFT, Location.BOTTOM, Location.TOP, Location.RIGHT]
    locs = []
    for loc in locs_all:
        if not ax._axes.getAxis(loc).isDrawTickLabel():
            locs.append(loc)
    for loc in locs:
        axis = ax._axes.getAxis(loc)
        if on is None:
            axis.setVisible(not axis.isVisible())
        else:
            axis.setVisible(on)
    draw_if_interactive()


def render_mode(mode=None):
    """
    Set or get the Axes rendering mode.

    JOGL is the default renderer.  ``java2d`` uses the Java2D renderer
    hierarchy for 2-D axes (and is also used automatically for vector export);
    figures containing 3-D/Earth axes keep using JOGL for interactive display.

    :param mode: (*string*) ``jogl`` or ``java2d``.  None returns the current
        mode without changing it.
    """
    if g_figure is None:
        figure()
    if mode is None:
        return 'java2d' if g_figure.isJava2D() else 'jogl'
    m = str(mode).lower()
    if m in ('java2d', '2d', 'vector'):
        g_figure.useJava2DRenderer()
    elif m in ('jogl', 'gl', 'opengl'):
        g_figure.useJOGLRenderer()
    else:
        raise ValueError("Unsupported render mode: " + str(mode))
    draw_if_interactive()


def antialias(b=None):
    """
    Set figure antialias or not.
    
    :param b: (*boolean*) Set figure antialias or not. Default is ``None``, means the opposite with 
        current status.
    """
    if g_figure is None:
        figure()

    g_figure.antialias = b


def stretch_to_fill(b=None):
    """
    Set 3D axes stretch-to-fill mode or not.

    When ``True`` (the default) the projected 3D box fills the axes area and
    its aspect is recalculated while the camera rotates, like the MATLAB
    stretch-to-fill behaviour. When ``False`` the box keeps a fixed,
    aspect-preserving shape while rotating, like MATLAB ``axis vis3d``.

    :param b: (*boolean*) Stretch to fill or not. Default is ``None``, means
        the opposite with current status.
    """
    global g_axes
    if g_axes is None or not hasattr(g_axes, 'stretch_to_fill'):
        g_axes = axes3d()

    if b is None:
        b = not g_axes.stretch_to_fill
    g_axes.stretch_to_fill = b
    draw_if_interactive()


def savefig(fname, width=None, height=None, dpi=None, sleep=None):
    """
    Save the current figure.
    
    :param fname: (*string*) A string containing a path to a filename. The output format
        is deduced from the extension of the filename. Supported format: 'png', 'bmp',
        'jpg', 'gif', 'tif', 'eps' and 'pdf'.
    :param width: (*int*) Optional, width of the output figure with pixel units. Default
        is None, the output figure size is same as *figures* window.
    :param height: (*int*) Optional, height of the output figure with pixel units. Default
        is None, the output figure size is same as *figures* window.
    :param dpi: (*int*) Optional, figure resolution.
    :param sleep: (*int*) Optional, sleep seconds. For web map tiles loading.
    """
    global g_axes
    global g_figure

    if batchmode and not g_figure is None:
        if width is None:
            width = g_figure.getWidth() if not g_figure is None else 600
        if height is None:
            height = g_figure.getHeight() if not g_figure is None else 400
        if dpi is None:
            JOGLUtil.saveImage(g_figure.chart, fname, width, height)
        else:
            JOGLUtil.saveImage(g_figure.chart, fname, width, height, dpi)
    else:
        if fname.endswith('.eps') or fname.endswith('.pdf'):
            dpi = None

        if dpi is None:
            if (not width is None) and (not height is None):
                g_figure.saveImage(fname, width, height, sleep)
            else:
                if sleep is None:
                    g_figure.saveImage(fname)
                else:
                    g_figure.saveImageSleep(fname, sleep)
        else:
            if (not width is None) and (not height is None):
                g_figure.saveImage(fname, dpi, width, height, sleep)
            else:
                g_figure.saveImage(fname, dpi, sleep)


def savefig_jpeg(fname, width=None, height=None, dpi=None):
    """
    Save the current figure as a jpeg file.
    
    :param fname: (*string*) A string containing a path to a filename. The output format
        is deduced from the extention of the filename. Supported format: 'jpg'.
    :param width: (*int*) Optional, width of the output figure with pixel units. Default
        is None, the output figure size is same as *figures* window.
    :param height: (*int*) Optional, height of the output figure with pixel units. Default
        is None, the output figure size is same as *figures* window.
    """
    # if (not width is None) and (not height is None):
    #    g_figure.setSize(width, height)
    # g_figure.paintGraphics()
    if not dpi is None:
        if (not width is None) and (not height is None):
            g_figure.saveImage_Jpeg(fname, width, height, dpi)
        else:
            g_figure.saveImage_Jpeg(fname, dpi)
    else:
        if (not width is None) and (not height is None):
            g_figure.saveImage(fname, width, height)
        else:
            g_figure.saveImage(fname)

        # Clear current axes


def cla():
    """
    Clear current axes.
    """
    global g_axes
    if not g_axes is None:
        if not g_figure is None:
            chart = g_figure.getChart()
            if not chart is None:
                g_figure.getChart().removePlot(g_axes._axes)
        g_axes = None
        draw_if_interactive()


# Delete current figure
def delfig():
    """
    Clear current figure.
    """
    if g_figure is None:
        return

    figureDock = migl.milapp.getFigureDock()
    figureDock.removeFigure(g_figure)

    global g_axes
    g_axes = None
    # draw_if_interactive()


# Clear current figure    
def clf():
    """
    Clear current figure.
    """
    if g_figure is None:
        return

    # if isinstance(g_figure, GLFigure):
    #     delfig()
    #     return

    if g_figure.getChart() is None:
        return

    g_figure.getChart().clearAll()
    global g_axes
    g_axes = None
    draw_if_interactive()


def cll():
    """
    Clear last added plot object.
    """
    if not g_axes is None:
        g_axes.cll()
        # g_axes._axes.removeLastGraphic()
        # g_axes._axes.setAutoExtent()
        # draw_if_interactive()


def clc():
    """
    Clear command window.
    """
    if not migl.milapp is None:
        console = migl.milapp.getConsoleDockable().getConsole()
        console.getTextPane().setText('')


@_copy_docstring_and_deprecators(Axes.set_title)
def title(label, loc='center', **kwargs):
    r = g_axes.set_title(label, loc, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Figure.set_title)
def suptitle(label, **kwargs):
    r = g_figure.set_title(label, **kwargs)
    # Reserve a top band for the figure title so the axes titles below it do
    # not overlap the super title.
    try:
        nlines = len(r.getTexts())
        fsize = r.getFont().getSize()
    except:
        nlines = 1
        fsize = 14
    fh = g_figure.getHeight() if g_figure.getHeight() > 0 else 600
    reserve = min(0.25, (fsize * 1.5 * nlines + 12) / float(fh))
    # Compress the whole subplot grid below the reserved band
    scale = 1. - reserve
    for ax in g_figure.axes:
        if ax._axes.isOuterPosActive():
            op = ax.outerposition
            if op is None:
                continue
            ax.outerposition = [op[0], op[1] * scale, op[2], op[3] * scale]
        else:
            #Subplots with an explicit wspace/hspace keep fixed, per-column
            #positions.  Updating their (unused) outer boxes would make every
            #panel active again at the same full-figure outer position and
            #stack them on top of each other.  Shrink their own fixed boxes.
            pos = ax.position
            if pos is None:
                continue
            #Reduce only the height so the bottom margin (for the x label in
            #the last row) stays unchanged; the freed band is taken at the top.
            ax.position = [pos[0], pos[1], pos[2], pos[3] * scale]
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Figure.set_xlabel)
def supxlabel(label, **kwargs):
    r = g_figure.set_xlabel(label, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Figure.set_ylabel)
def supylabel(label, **kwargs):
    r = g_figure.set_ylabel(label, **kwargs)
    draw_if_interactive()
    return r


def left_title(label, **kwargs):
    """
    Set a left subtitle of the current axes.
    
    :param label: (*string*) Title string.
    :param fontname: (*string*) Font name. Default is ``None``, using ``Arial`` .
    :param fontsize: (*int*) Font size. Default is ``14`` .
    :param bold: (*boolean*) Is bold font or not. Default is ``False`` .
    :param color: (*color*) Title string color. Default is ``black`` .    
    """
    if not kwargs.has_key('bold'):
        kwargs['bold'] = False
    if not kwargs.has_key('xalign'):
        kwargs['xalign'] = 'left'
    r = g_axes.set_title(label, loc='left', **kwargs)
    draw_if_interactive()
    return r


def right_title(label, **kwargs):
    """
    Set a right subtitle of the current axes.
    
    :param label: (*string*) Title string.
    :param fontname: (*string*) Font name. Default is ``None``, using ``Arial`` .
    :param fontsize: (*int*) Font size. Default is ``14`` .
    :param bold: (*boolean*) Is bold font or not. Default is ``False`` .
    :param color: (*color*) Title string color. Default is ``black`` .    
    """
    if not kwargs.has_key('bold'):
        kwargs['bold'] = False
    if not kwargs.has_key('xalign'):
        kwargs['xalign'] = 'right'
    r = g_axes.set_title(label, loc='right', **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.set_xlabel)
def xlabel(label, **kwargs):
    g_axes.set_xlabel(label, **kwargs)
    draw_if_interactive()


@_copy_docstring_and_deprecators(Axes.set_ylabel)
def ylabel(label, **kwargs):
    g_axes.set_ylabel(label, **kwargs)
    draw_if_interactive()


def zlabel(label, **kwargs):
    """
    Set the z axis label of the current axes.

    :param label: (*string*) Label string.
    :param fontname: (*string*) Font name. Default is ``Arial`` .
    :param fontsize: (*int*) Font size. Default is ``14`` .
    :param bold: (*boolean*) Is bold font or not. Default is ``True`` .
    :param color: (*color*) Label string color. Default is ``black`` .
    """
    global g_axes
    if not isinstance(g_axes, Axes3D):
        return

    g_axes.set_zlabel(label, **kwargs)
    draw_if_interactive()


def xticks(*args, **kwargs):
    """
    Set the x-limits of the current tick locations and labels.
    
    :param locs: (*array_like*) Tick locations.
    :param labels: (*string list*) Tick labels.
    :param fontname: (*string*) Font name. Default is ``Arial`` .
    :param fontsize: (*int*) Font size. Default is ``14`` .
    :param bold: (*boolean*) Is bold font or not. Default is ``True`` .
    :param color: (*color*) Tick label string color. Default is ``black`` .
    :param rotation: (*float*) Tick label rotation angle. Default is 0.
    """
    if len(args) > 0:
        locs = args[0]
        if len(locs) > 0:
            if isinstance(locs, NDArray):
                locs = locs.aslist()
            if isinstance(locs[0], datetime.datetime):
                for i in range(len(locs)):
                    locs[i] = miutil.date2num(locs[i])
        g_axes.set_xticks(locs)
        args = args[1:]
    if len(args) > 0:
        labels = args[0]
        if isinstance(labels, NDArray):
            labels = labels.aslist()
    else:
        labels = None
    g_axes.set_xticklabels(labels, **kwargs)

    draw_if_interactive()


def yticks(*args, **kwargs):
    """
    Set the y-limits of the current tick locations and labels.
    
    :param locs: (*array_like*) Tick locations.
    :param labels: (*string list*) Tick labels.
    :param fontname: (*string*) Font name. Default is ``Arial`` .
    :param fontsize: (*int*) Font size. Default is ``14`` .
    :param bold: (*boolean*) Is bold font or not. Default is ``True`` .
    :param color: (*color*) Tick label string color. Default is ``black`` .
    :param rotation: (*float*) Tick label rotation angle. Default is 0.
    """
    if len(args) > 0:
        locs = args[0]
        if len(locs) > 0:
            if isinstance(locs, NDArray):
                locs = locs.aslist()
            if isinstance(locs[0], datetime.datetime):
                for i in range(len(locs)):
                    locs[i] = miutil.date2num(locs[i])
        g_axes.set_yticks(locs)
        args = args[1:]
    if len(args) > 0:
        labels = args[0]
        if isinstance(labels, NDArray):
            labels = labels.aslist()
    else:
        labels = None
    g_axes.set_yticklabels(labels, **kwargs)

    draw_if_interactive()


def zticks(*args, **kwargs):
    """
    Set the z-limits of the current tick locations and labels.
    
    :param locs: (*array_like*) Tick locations.
    :param labels: (*string list*) Tick labels.
    :param fontname: (*string*) Font name. Default is ``Arial`` .
    :param fontsize: (*int*) Font size. Default is ``14`` .
    :param bold: (*boolean*) Is bold font or not. Default is ``True`` .
    :param color: (*color*) Tick label string color. Default is ``black`` .
    :param rotation: (*float*) Tick label rotation angle. Default is 0.
    """
    if not isinstance(g_axes, Axes3D):
        return

    if len(args) > 0:
        locs = args[0]
        if len(locs) > 0:
            if isinstance(locs, NDArray):
                locs = locs.aslist()
            if isinstance(locs[0], datetime.datetime):
                for i in range(len(locs)):
                    locs[i] = miutil.date2num(locs[i])
        g_axes.set_zticks(locs)
        args = args[1:]
    if len(args) > 0:
        labels = args[0]
        if isinstance(labels, NDArray):
            labels = labels.aslist()
    else:
        labels = None
    g_axes.set_zticklabels(labels, **kwargs)

    draw_if_interactive()


@_copy_docstring_and_deprecators(Axes.minorticks_on)
def minorticks_on():
    g_axes.minorticks_on()


@_copy_docstring_and_deprecators(Axes.minorticks_off)
def minorticks_off():
    g_axes.minorticks_off()


def text(x, y, s, **kwargs):
    """
    Add text to the axes. Add text in string *s* to axis at location *x* , *y* , data
    coordinates.
    
    :param x: (*float*) Data x coordinate.
    :param y: (*float*) Data y coordinate.
    :param s: (*string*) Text.
    :param fontname: (*string*) Font name. Default is ``Arial`` .
    :param fontsize: (*int*) Font size. Default is ``14`` .
    :param bold: (*boolean*) Is bold font or not. Default is ``False`` .
    :param color: (*color*) Tick label string color. Default is ``black`` .
    :param coordinates=['axes'|'figure'|'data'|'inches']: (*string*) Coordinate system and units for 
        *X, Y*. 'axes' and 'figure' are normalized coordinate system with 0,0 in the lower left and 
        1,1 in the upper right, 'data' are the axes data coordinates (Default value); 'inches' is 
        position in the figure in inches, with 0,0 at the lower left corner.
    """
    ctext = plotutil.text(x, y, s, **kwargs)
    coordinates = kwargs.pop('coordinates', 'data')
    if coordinates == 'figure':
        g_figure.getChart().addText(ctext)
    else:
        if isinstance(g_axes, MapAxes):
            islonlat = kwargs.pop('islonlat', True)
            g_axes._axes.addText(ctext, islonlat)
        else:
            g_axes._axes.addText(ctext)
    draw_if_interactive()
    return ctext


@_copy_docstring_and_deprecators(Axes.text)
def text3(x, y, z, s, zdir=None, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.text(x, y, z, s, zdir, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.axis)
def axis(arg=None, **kwargs):
    r = g_axes.axis(arg, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(MapAxes.axis)
def axism(limits=None, lonlat=True):
    r = g_axes.axis(limits, lonlat)
    if r is not None:
        draw_if_interactive()


@_copy_docstring_and_deprecators(Axes.grid)
def grid(b=None, **kwargs):
    g_axes.grid(b, **kwargs)


@_copy_docstring_and_deprecators(Axes.set_xlim)
def xlim(xmin, xmax):
    g_axes.set_xlim(xmin, xmax)


@_copy_docstring_and_deprecators(Axes.set_ylim)
def ylim(ymin, ymax):
    g_axes.set_ylim(ymin, ymax)


@_copy_docstring_and_deprecators(Axes3D.set_zlim)
def zlim(zmin, zmax):
    g_axes.set_zlim(zmin, zmax)


@_copy_docstring_and_deprecators(Axes.set_xinverted)
def xinverted(value):
    g_axes.set_xinverted(value)


@_copy_docstring_and_deprecators(Axes.set_yinverted)
def yinverted(value):
    g_axes.set_yinverted(value)


@_copy_docstring_and_deprecators(Axes.set_xscale)
def xscale(value):
    g_axes.set_xscale(value)


@_copy_docstring_and_deprecators(Axes.set_yscale)
def yscale(value):
    g_axes.set_yscale(value)


@_copy_docstring_and_deprecators(Axes.legend)
def legend(*args, **kwargs):
    r = g_axes.legend(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


def readlegend(fn):
    """
    Read legend from a legend file (.lgs).
    
    :param fn: (*string*) Legend file name.
    
    :returns: (*LegendScheme*) Legend.
    """
    if os.path.exists(fn):
        ls = LegendScheme()
        ls.importFromXMLFile(fn, False)
        return ls
    else:
        print('File not exists: ' + fn)
        return None


@_copy_docstring_and_deprecators(Axes.colorbar)
def colorbar(mappable=None, **kwargs):
    cax = kwargs.pop('cax', None)
    if cax is None:
        cax = g_axes
    cb = cax.colorbar(mappable, **kwargs)
    draw_if_interactive()
    return cb


@_copy_docstring_and_deprecators(Axes.imshow)
def imshow(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()

    r = g_axes.imshow(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.pcolor)
def pcolor(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()

    r = g_axes.pcolor(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.gridshow)
def gridshow(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    # else:
    #     if g_axes.axestype != 'cartesian':
    #         g_axes = axes()

    r = g_axes.gridshow(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.contour)
def contour(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()

    r = g_axes.contour(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.contourf)
def contourf(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()

    r = g_axes.contourf(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.quiver)
def quiver(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()

    r = g_axes.quiver(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.quiver3)
def quiver3(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    return g_axes.quiver3(*args, **kwargs)


@_copy_docstring_and_deprecators(Axes.barbs)
def barbs(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()

    r = g_axes.barbs(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.streamplot)
def streamplot(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()

    r = g_axes.streamplot(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(MapAxes.scatter)
def scatterm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.scatter(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.streamplot3)
def streamplot3(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.streamplot3(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.streamslice)
def streamslice(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.streamslice(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(MapAxes.plot)
def plotm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.plot(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(MapAxes2D.stationmodel)
def stationmodel(smdata, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.stationmodel(smdata, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(MapAxes.imshow)
def imshowm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.imshow(*args, **kwargs)
    if r is not None:
        draw_if_interactive()

    return r


@_copy_docstring_and_deprecators(MapAxes.contour)
def contourm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.contour(*args, **kwargs)
    if r is not None:
        draw_if_interactive()

    return r


@_copy_docstring_and_deprecators(MapAxes.contourf)
def contourfm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.contourf(*args, **kwargs)
    if r is not None:
        draw_if_interactive()

    return r


@_copy_docstring_and_deprecators(MapAxes.pcolor)
def pcolorm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.pcolor(*args, **kwargs)
    if r is not None:
        draw_if_interactive()

    return r


@_copy_docstring_and_deprecators(MapAxes.gridshow)
def gridshowm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.gridshow(*args, **kwargs)
    if r is not None:
        draw_if_interactive()

    return r


@_copy_docstring_and_deprecators(MapAxes.quiver)
def quiverm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.quiver(*args, **kwargs)
    if r is not None:
        draw_if_interactive()

    return r


@_copy_docstring_and_deprecators(Axes.quiverkey)
def quiverkey(*args, **kwargs):
    g_axes.quiverkey(*args, **kwargs)
    draw_if_interactive()


@_copy_docstring_and_deprecators(MapAxes.barbs)
def barbsm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.barbs(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(MapAxes.streamplot)
def streamplotm(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
    else:
        if not isinstance(g_axes, (MapAxes, MapAxes2D)):
            g_axes = axesm()

    r = g_axes.streamplot(*args, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.clabel)
def clabel(layer, **kwargs):
    """
    Add contour layer labels.
    
    :param layer: (*MILayer*) The contour layer.
    :param fontname, fontsize: The font arguments.
    :param color: (*color*) The label color. Default is ``None``, the label color will be set as
        same as color of the line.
    :param dynamic: (*boolean*) Draw labels dynamic or not. Default is ``True``.
    :param drawshadow: (*boolean*) Draw shadow under labels or not.
    :param fieldname: (*string*) The field name used for label.
    :param xoffset: (*int*) X offset of the labels.
    :param yoffset: (int*) Y offset of the labels.
    :param avoidcoll: (*boolean*) Avoid labels collision or not.
    """
    g_axes.clabel(layer, **kwargs)
    draw_if_interactive()


@_copy_docstring_and_deprecators(MapAxes.webmap)
def webmap(provider='OpenStreetMap', zorder=0):
    layer = g_axes.webmap(provider, zorder)
    draw_if_interactive()
    return layer


@_copy_docstring_and_deprecators(MapAxes.geoshow)
def geoshow(*args, **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axesm()
        #g_axes = axes()
    else:
        if not isinstance(g_axes, (MapAxes, Axes)):
            g_axes = axesm()
            #g_axes = axes()

    r = g_axes.geoshow(*args, **kwargs)
    if r is not None:
        draw_if_interactive()

    return r


@_copy_docstring_and_deprecators(Axes.taylor_diagram)
def taylor_diagram(stddev, correlation, std_max=1.65, labels=None, ref_std=1., colors=None,
                   **kwargs):
    global g_axes
    if g_figure is None:
        figure()

    if g_axes is None:
        g_axes = axes()
    else:
        if g_axes.axestype != 'cartesian':
            g_axes = axes(position=[0.13, 0.11, 0.775, 0.75])

    r = g_axes.taylor_diagram(stddev, correlation, std_max, labels, ref_std, colors, **kwargs)
    if r is not None:
        draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.set_lighting)
def lighting(enable=True, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    g_axes.set_lighting(enable, **kwargs)
    draw_if_interactive()


@_copy_docstring_and_deprecators(Axes.material)
def material(mvalues):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    g_axes.material = mvalues


@_copy_docstring_and_deprecators(Axes.view)
def view(*args):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.view(*args)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.mesh)
def mesh(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.mesh(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.mesh)
def meshc(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes3D):
            g_axes = axes3d()

    r = g_axes.meshc(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.surf)
def surf(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.surf(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.surfc)
def surfc(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3d()

    r = g_axes.surfc(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.trisurf)
def trisurf(T, x, y, z, normal=None, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.trisurf(T, x, y, z, normal, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.model)
def model(T, x, y, z, normal=None, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.model(T, x, y, z, normal, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.slice)
def slice3(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.slice(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.contour3)
def contour3(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.contour3(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.contourslice)
def contourslice(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.contourslice(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.contourfslice)
def contourfslice(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.contourfslice(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.isosurface)
def isosurface(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.isosurface(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.fimplicit3)
def fimplicit3(f, interval=[-5., 5.], mesh_density=35, *args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.fimplicit3(f, interval, mesh_density, *args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.particles)
def particles(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.particles(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(Axes.volumeplot)
def volumeplot(*args, **kwargs):
    global g_axes
    if g_axes is None:
        g_axes = axes3d()
    else:
        if not isinstance(g_axes, Axes):
            g_axes = axes3dgl()

    r = g_axes.volumeplot(*args, **kwargs)
    draw_if_interactive()
    return r


@_copy_docstring_and_deprecators(plotutil.makecolors)
def makecolors(n, cmap='matlab_jet', reverse=False, alpha=None, start=None, stop=None):
    return plotutil.makecolors(n, cmap, reverse, alpha, start, stop)


@_copy_docstring_and_deprecators(plotutil.makemarkers)
def makemarkers(n):
    return plotutil.makemarkers(n)


@_copy_docstring_and_deprecators(plotutil.makelegend)
def makelegend(source, **kwargs):
    return plotutil.makelegend(source, **kwargs)


def makesymbolspec(geometry, *args, **kwargs):
    """
    Make a legend.
    
    :param geometry: (*string*) Geometry type. [point | line | polygon].
    :param levels: (*array_like*) Value levels. Default is ``None``, not used.
    :param colors: (*list*) Colors. Default is ``None``, not used.
    :param legend break parameter maps: (*map*) Legend breaks.
    :param field: (*string*) The field to be used in the legend.
    
    :returns: Created legend.
    """
    shapetype = GeometryType.IMAGE
    if geometry == 'point':
        shapetype = GeometryType.POINT
    elif geometry == 'line':
        shapetype = GeometryType.LINESTRING
    elif geometry == 'polygon':
        shapetype = GeometryType.POLYGON

    levels = kwargs.pop('levels', None)
    cols = kwargs.pop('colors', None)
    field = kwargs.pop('field', '')
    if not levels is None and not cols is None:
        if isinstance(levels, NDArray):
            levels = levels.aslist()
        colors = []
        for cobj in cols:
            colors.append(plotutil.getcolor(cobj))
        ls = LegendManage.createLegendScheme(shapetype, levels, colors)
        plotutil.setlegendscheme(ls, **kwargs)
        ls.setFieldName(field)
        values = kwargs.pop('values', None)
        if values is None:
            return ls
        else:
            nls = LegendScheme(ls.getShapeType())
            for v in values:
                nls.addLegendBreak(ls.findLegendBreak(v))
            return nls

    n = len(args)
    isunique = True
    if n == 0:
        ls = LegendManage.createSingleSymbolLegendScheme(shapetype)
        plotutil.setlegendscheme(ls, **kwargs)
    elif n == 1 and isinstance(args[0], int):
        ls = LegendManage.createUniqValueLegendScheme(args[0], shapetype)
        plotutil.setlegendscheme(ls, **kwargs)
    else:
        ls = LegendScheme(shapetype)
        for arg in args:
            if isinstance(arg, (list, tuple)):
                for argi in arg:
                    lb, isu = plotutil.getlegendbreak(geometry, **argi)
                    if isunique and not isu:
                        isunique = False
                    ls.addLegendBreak(lb)
            else:
                lb, isu = plotutil.getlegendbreak(geometry, **arg)
                if isunique and not isu:
                    isunique = False
                ls.addLegendBreak(lb)

    ls.setFieldName(field)
    if ls.getBreakNum() > 1:
        if isunique:
            ls.setLegendType(LegendType.UNIQUE_VALUE)
        else:
            ls.setLegendType(LegendType.GRADUATED_COLOR)

    return ls


def weatherspec(weather='all', size=20, color='b'):
    """
    Make a weather symbol legend.
    
    :param weather: (*string or list*) The weather index list. Defaul is ``all``, used all weathers.
    :param size: (*string*) The weather symbol size.
    :param color: (*color*) The weather symbol color.
    
    :returns: Weather symbol legend.
    """
    if isinstance(weather, str):
        wlist = LegendManage.getWeatherTypes(weather)
    else:
        wlist = weather
    c = plotutil.getcolor(color)
    return LegendManage.createWeatherLegendScheme(wlist, size, c)


def cloudspec(size=12, color='b'):
    """
    Make a cloud amount symbol legend.

    :param size: (*string*) The symbol size.
    :param color: (*color*) The symbol color.
    
    :returns: Cloud amount symbol legend.
    """
    c = plotutil.getcolor(color)
    return LegendManage.createCloudLegendScheme(size, c)


@_copy_docstring_and_deprecators(MapAxes2D.masklayer)
def masklayer(mobj, layers):
    g_axes.masklayer(mobj, layers)
    draw_if_interactive()


def gifanimation(filename, repeat=0, delay=1000):
    """
    Create a gif animation file
    
    :param: repeat: (*int, Default 0*) Animation repeat time number. 0 means repeat forever.
    :param: delay: (*int, Default 1000*) Animation frame delay time with units of millsecond.
    
    :returns: Gif animation object.
    """
    encoder = AnimatedGifEncoder()
    encoder.setRepeat(repeat)
    encoder.setDelay(delay)
    encoder.start(filename)
    return encoder


def gifaddframe(animation, width=None, height=None, dpi=None, image=None):
    """
    Add a frame to a gif animation object
    
    :param animation: Gif animation object
    :param width: (*int*) Image width
    :param height: (*int*) Image height
    :param dpi: (*int*) Image resolution
    :param image: (*image*) The image, default is None means the image will be created from the current
        figure.
    """
    if image is None:
        if dpi is None:
            if width is None or height is None:
                animation.addFrame(g_figure.paintViewImage())
            else:
                animation.addFrame(g_figure.paintViewImage(width, height))
        else:
            if width is None or height is None:
                animation.addFrame(g_figure.paintViewImage(dpi))
            else:
                animation.addFrame(g_figure.paintViewImage(width, height, dpi))
    else:
        animation.addFrame(image)


def giffinish(animation):
    """
    Finish a gif animation object and write gif animation image file
    
    :param animation: Gif animation object
    """
    animation.finish()


def clear():
    """
    Clear all variables.
    """
    migl.milapp.delVariables()


def gc_collect():
    """
    Clear variables and release memory
    """
    clear()
    import gc
    gc.collect()


def refresh():
    """
    Refresh the figure
    """
    migl.milapp.getFigureDock().setVisible(False)
    migl.milapp.getFigureDock().setVisible(True)
