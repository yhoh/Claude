"""`python -m logviewer`로 실행할 때의 진입점."""

import sys

from .cli import main

sys.exit(main())
