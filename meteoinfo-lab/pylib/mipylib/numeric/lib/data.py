"""
Data generation functions
"""

from mipylib import numeric as np


__all__ = ['peaks', 'flow']


def peaks(*args, **kwargs):
    """
    Peaks function.

    :param x: (*int or array*) X coordinate array.
    :param y: (*array*) Y coordinate array.
    :param return_coords: (*bool*) Output x, y or not. Default is ``True``.

    :return: (*array*) Peaks function result array.
    """
    n = len(args)
    if n == 0:
        x = np.linspace(-3, 3, 49)
        x, y = np.meshgrid(x, x)
    elif n == 1:
        x = args[0]
        if isinstance(x, int):
            x = np.linspace(-3, 3, x)
        x, y = np.meshgrid(x, x)
    else:
        x = args[0]
        y = args[1]
        if x.ndim == 1:
            x, y = np.meshgrid(x, y)

    z = 3*(1-x)**2*exp(-(x**2) - (y+1)**2) - 10*(x/5. - x**3 - y**5)*exp(-x**2-y**2) - 1./3*exp(-(x+1)**2 - y**2)

    return_coords = kwargs.pop('return_coords', True)
    if return_coords:
        return x, y, z
    else:
        return z


def flow(*args, **kwargs):
    """
    Equivalent of MATLAB's flow function.

    Syntax
    -------------
    v = flow          -> 25-by-50-by-25 array
    v = flow(n)       -> n-by-2n-by-n array
    v = flow(x, y, z)
    [x,y,z,v] = flow(...)

    Parameters
    ----------
    n : int, optional
        Grid size. Default is 25.
        The output shape is (n, 2*n, n).

    return_coords : bool, optional
        If True, return X, Y, Z, v.
        If False, return only v.

    Returns
    -------
    v : ndarray
        Speed-volume data.
    X, Y, Z, v : tuple of ndarray
        Returned only when return_coords=True.
    """
    nargs = len(args)
    if nargs == 3:
        x = np.asarray(args[0])
        y = np.asarray(args[1])
        z = np.asarray(args[2])
        # If vectors are supplied, build a 3-D grid.
        if x.ndim == 1 and y.ndim == 1 and z.ndim == 1:
            X, Y, Z = np.meshgrid(x, y, z)
        else:
            # Assume x, y, and z are already 3-D coordinate arrays.
            X, Y, Z = x, y, z
    else:
        n = 25
        # MATLAB flow uses x and z with n points, and y with 2*n points.
        x = np.linspace(-3.0, 3.0, n)
        y = np.linspace(-3.0, 3.0, 2 * n)
        z = np.linspace(-3.0, 3.0, n)

        # n-by-2n-by-n output shape.
        X, Y, Z = np.meshgrid(x, y, z)

    # Compute the jet speed profile.
    # Radial distance squared in the y-z plane.
    r2 = Y**2 + Z**2
    # Axial decay and radial spreading.
    v = np.exp(-(X**2 + 0.25 * r2)) / (1.0 + 0.5 * r2 + 0.1 * X**2)

    if return_coords:
        return X, Y, Z, v
    else:
        return v
